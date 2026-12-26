package com.aleksandar_damnjanovic.forge_node;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.concurrent.atomic.AtomicLong;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AuthFilter extends OncePerRequestFilter {

	private final TokenService tokenService;
	private final AuConfigController auConfigController;

	@Autowired(required = false)
	private NetworkTrafficTracker trafficTracker;

	public AuthFilter(TokenService tokenService, AuConfigController auConfigController) {
		this.tokenService = tokenService;
		this.auConfigController = auConfigController;
	}

	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain filterChain) throws ServletException, IOException {

		String path = request.getRequestURI();
		NetworkTrafficTracker tracker = "/api/system/internal/aau-mqtt-traffic".equals(path) ? null : this.trafficTracker;
		boolean internal = tracker != null && NetworkTrafficTracker.isInternalRequest(request);
		String partId = tracker != null ? tracker.classifyHttpPath(path, internal) : null;
		HttpServletRequest reqToUse = tracker != null ? new CountingRequestWrapper(request) : request;
		HttpServletResponse respToUse = tracker != null ? new CountingResponseWrapper(response, tracker, partId, internal) : response;
		if (tracker != null) {
			tracker.incrementRequests(partId, internal);
		}

		try {
			// Never expose internal backend scripts or credential configs over HTTP
			if (path.endsWith(".conf") || path.endsWith(".py")) {
				respToUse.setStatus(HttpServletResponse.SC_FORBIDDEN);
				respToUse.setContentType(MediaType.APPLICATION_JSON_VALUE);
				respToUse.getOutputStream().write("{\"ok\":false,\"error\":\"Forbidden\"}".getBytes(StandardCharsets.UTF_8));
				return;
			}

			if (isPublicPath(path)
					|| path.startsWith("/api/delegate/")
					|| path.startsWith("/api/numpads/public/")
					|| path.startsWith("/api/u/")
					|| path.equals("/u")
					|| path.startsWith("/u/")) {
				filterChain.doFilter(reqToUse, respToUse);
				return;
			}

			// Allow local AAU process to notify StreamerController, MonitorController, and Spark AAU-MQTT traffic tracker
			if ("/api/streamer/internal/channel".equals(path)
					|| "/api/monitor/internal/event".equals(path)
					|| "/api/system/internal/aau-mqtt-traffic".equals(path)) {
				String addr = reqToUse.getRemoteAddr();
				if ("127.0.0.1".equals(addr) || "0:0:0:0:0:0:0:1".equals(addr) || "::1".equals(addr)) {
					filterChain.doFilter(reqToUse, respToUse);
					return;
				}
			}

			// Allow AI skill / API key authentication on /api/au/command
			if ("/api/au/command".equals(path)) {
				String apiKey = extractApiKey(reqToUse);
				if (apiKey != null && auConfigController.isValidApiKey(apiKey)) {
					filterChain.doFilter(reqToUse, respToUse);
					return;
				}
			}

			String token = AuthController.extractToken(reqToUse);
			String subject = tokenService.validateAndGetSubject(token);

			if (subject == null) {
				if (path.startsWith("/api/")) {
					respToUse.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
					respToUse.setContentType(MediaType.APPLICATION_JSON_VALUE);
					respToUse.getOutputStream().write("{\"ok\":false,\"error\":\"Unauthorized\"}".getBytes(StandardCharsets.UTF_8));
				} else {
					respToUse.sendRedirect("/login.html");
				}
				return;
			}

			filterChain.doFilter(reqToUse, respToUse);
		} finally {
			if (tracker != null && reqToUse instanceof CountingRequestWrapper crw) {
				long rxBytes = estimateRequestHeaderBytes(reqToUse) + crw.getBodyBytesRead();
				tracker.recordRx(partId, rxBytes, internal);
			}
			if (tracker != null && respToUse instanceof CountingResponseWrapper cw) {
				cw.flushCounterIfWriterUsed();
				tracker.recordTx(partId, estimateResponseHeaderBytes(respToUse), internal);
			}
		}
	}

	private static long estimateRequestHeaderBytes(HttpServletRequest req) {
		long total = 16L + (req.getMethod() != null ? req.getMethod().length() : 3)
				+ (req.getRequestURI() != null ? req.getRequestURI().length() : 1);
		if (req.getQueryString() != null) {
			total += req.getQueryString().length() + 1L;
		}
		Enumeration<String> names = req.getHeaderNames();
		if (names != null) {
			while (names.hasMoreElements()) {
				String name = names.nextElement();
				String val = req.getHeader(name);
				total += (name != null ? name.length() : 0) + (val != null ? val.length() : 0) + 4L;
			}
		}
		return total;
	}

	private static long estimateResponseHeaderBytes(HttpServletResponse resp) {
		long total = 20L;
		for (String name : resp.getHeaderNames()) {
			for (String val : resp.getHeaders(name)) {
				total += (name != null ? name.length() : 0) + (val != null ? val.length() : 0) + 4L;
			}
		}
		return total;
	}

	private static final class CountingRequestWrapper extends HttpServletRequestWrapper {
		private final AtomicLong bodyBytes = new AtomicLong(0L);
		private CountingServletInputStream wrappedStream;
		private BufferedReader reader;

		CountingRequestWrapper(HttpServletRequest request) {
			super(request);
		}

		long getBodyBytesRead() {
			return bodyBytes.get();
		}

		@Override
		public ServletInputStream getInputStream() throws IOException {
			if (wrappedStream == null) {
				wrappedStream = new CountingServletInputStream(super.getInputStream(), bodyBytes);
			}
			return wrappedStream;
		}

		@Override
		public BufferedReader getReader() throws IOException {
			if (reader == null) {
				String enc = getCharacterEncoding();
				reader = new BufferedReader(new InputStreamReader(
						getInputStream(),
						enc != null && !enc.isBlank() ? enc : StandardCharsets.UTF_8.name()));
			}
			return reader;
		}
	}

	private static final class CountingServletInputStream extends ServletInputStream {
		private final ServletInputStream delegate;
		private final AtomicLong counter;

		CountingServletInputStream(ServletInputStream delegate, AtomicLong counter) {
			this.delegate = delegate;
			this.counter = counter;
		}

		@Override
		public boolean isFinished() {
			return delegate.isFinished();
		}

		@Override
		public boolean isReady() {
			return delegate.isReady();
		}

		@Override
		public void setReadListener(ReadListener readListener) {
			delegate.setReadListener(readListener);
		}

		@Override
		public int read() throws IOException {
			int b = delegate.read();
			if (b >= 0) {
				counter.incrementAndGet();
			}
			return b;
		}

		@Override
		public int read(byte[] b) throws IOException {
			int n = delegate.read(b);
			if (n > 0) {
				counter.addAndGet(n);
			}
			return n;
		}

		@Override
		public int read(byte[] b, int off, int len) throws IOException {
			int n = delegate.read(b, off, len);
			if (n > 0) {
				counter.addAndGet(n);
			}
			return n;
		}

		@Override
		public long skip(long n) throws IOException {
			return delegate.skip(n);
		}

		@Override
		public int available() throws IOException {
			return delegate.available();
		}

		@Override
		public void close() throws IOException {
			delegate.close();
		}
	}

	private static final class CountingResponseWrapper extends HttpServletResponseWrapper {
		private final NetworkTrafficTracker tracker;
		private final String partId;
		private final boolean internal;
		private CountingServletOutputStream wrappedOut;
		private PrintWriter writer;

		CountingResponseWrapper(HttpServletResponse response, NetworkTrafficTracker tracker, String partId, boolean internal) {
			super(response);
			this.tracker = tracker;
			this.partId = partId;
			this.internal = internal;
		}

		@Override
		public ServletOutputStream getOutputStream() throws IOException {
			if (wrappedOut == null) {
				wrappedOut = new CountingServletOutputStream(super.getOutputStream(), tracker, partId, internal);
			}
			return wrappedOut;
		}

		@Override
		public PrintWriter getWriter() throws IOException {
			if (writer == null) {
				String enc = getCharacterEncoding();
				writer = new PrintWriter(new OutputStreamWriter(
						getOutputStream(),
						enc != null && !enc.isBlank() ? enc : StandardCharsets.UTF_8.name()));
			}
			return writer;
		}

		@Override
		public void flushBuffer() throws IOException {
			if (writer != null) {
				writer.flush();
			}
			super.flushBuffer();
		}

		void flushCounterIfWriterUsed() {
			if (writer != null) {
				writer.flush();
			}
		}
	}

	private static final class CountingServletOutputStream extends ServletOutputStream {
		private final ServletOutputStream delegate;
		private final NetworkTrafficTracker tracker;
		private final String partId;
		private final boolean internal;

		CountingServletOutputStream(ServletOutputStream delegate, NetworkTrafficTracker tracker, String partId, boolean internal) {
			this.delegate = delegate;
			this.tracker = tracker;
			this.partId = partId;
			this.internal = internal;
		}

		@Override
		public boolean isReady() {
			return delegate.isReady();
		}

		@Override
		public void setWriteListener(WriteListener writeListener) {
			delegate.setWriteListener(writeListener);
		}

		@Override
		public void write(int b) throws IOException {
			delegate.write(b);
			tracker.recordTx(partId, 1L, internal);
		}

		@Override
		public void write(byte[] b) throws IOException {
			delegate.write(b);
			if (b != null && b.length > 0) {
				tracker.recordTx(partId, b.length, internal);
			}
		}

		@Override
		public void write(byte[] b, int off, int len) throws IOException {
			delegate.write(b, off, len);
			if (len > 0) {
				tracker.recordTx(partId, len, internal);
			}
		}

		@Override
		public void flush() throws IOException {
			delegate.flush();
		}

		@Override
		public void close() throws IOException {
			delegate.close();
		}
	}

	private String extractApiKey(HttpServletRequest request) {
		String header = request.getHeader("X-API-Key");
		if (header != null && !header.isBlank()) {
			return header.trim();
		}
		String fnHeader = request.getHeader("X-Forge-Node-Key");
		if (fnHeader != null && !fnHeader.isBlank()) {
			return fnHeader.trim();
		}
		String auth = request.getHeader("Authorization");
		if (auth != null && auth.regionMatches(true, 0, "Bearer ", 0, 7)) {
			String bearer = auth.substring(7).trim();
			if (!bearer.isEmpty()) {
				return bearer;
			}
		}
		return null;
	}

	private boolean isPublicPath(String path) {
		return "/login".equals(path)
				|| "/login.html".equals(path)
				|| "/user-dashboard-view.html".equals(path)
				|| "/user-dashboard-view.js".equals(path)
				|| "/api/auth/login".equals(path)
				|| "/api/auth/logout".equals(path)
				|| "/api/auth/status".equals(path)
				|| "/api/theme".equals(path)
				|| "/theme.js".equals(path)
				|| "/analytics-charts.js".equals(path)
				|| "/ai-assistant.js".equals(path)
				|| "/viz-2d-live.js".equals(path)
				|| "/viz-2d.css".equals(path)
				|| "/script-editor/parser.js".equals(path)
				|| "/script-editor/node-map-core.js".equals(path)
				|| "/script-editor/styles.css".equals(path)
				|| "/Forge Node Studio Icon.png".equals(path)
				|| "/Forge%20Node%20Studio%20Icon.png".equals(path)
				|| path.startsWith("/icons/")
				|| path.startsWith("/vendor/vega/")
				|| "/favicon.ico".equals(path);
	}
}
