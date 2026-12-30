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
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Enumeration;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.GZIPOutputStream;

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
		boolean enableGzipBuffer = tracker != null && shouldBufferForGzip(request, path);
		HttpServletRequest reqToUse = tracker != null ? new CountingRequestWrapper(request) : request;
		HttpServletResponse respToUse = tracker != null
				? new CountingResponseWrapper(response, tracker, partId, internal, enableGzipBuffer, path)
				: response;
		if (tracker != null) {
			tracker.incrementRequests(partId, internal);
		}

		boolean failed = false;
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
					|| path.startsWith("/u/")
					|| path.startsWith("/broadcast/")) {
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
		} catch (Throwable t) {
			failed = true;
			throw t;
		} finally {
			if (tracker != null && reqToUse instanceof CountingRequestWrapper crw) {
				long rxBytes = estimateRequestHeaderBytes(reqToUse) + crw.getBodyBytesRead();
				tracker.recordRx(partId, rxBytes, internal);
			}
			if (tracker != null && respToUse instanceof CountingResponseWrapper cw) {
				if (!failed) {
					cw.finishResponse();
				}
				tracker.recordTx(partId, estimateResponseHeaderBytes(response), internal);
			}
		}
	}

	private static final int GZIP_MIN_BYTES = 512;
	private static final int MAX_GZIP_BUFFER_BYTES = 4 * 1024 * 1024;
	private static final Set<String> COMPRESSIBLE_TYPES = Set.of(
			"application/json",
			"text/html",
			"text/css",
			"application/javascript",
			"application/x-javascript",
			"text/javascript",
			"text/plain",
			"image/svg+xml"
	);

	private static boolean shouldBufferForGzip(HttpServletRequest req, String path) {
		if ("HEAD".equalsIgnoreCase(req.getMethod()) || req.getHeader("Range") != null) {
			return false;
		}
		String accept = req.getHeader("Accept");
		if (accept != null && accept.toLowerCase(Locale.ROOT).contains("text/event-stream")) {
			return false;
		}
		String lowerPath = path == null ? "" : path.toLowerCase(Locale.ROOT);
		if (lowerPath.endsWith("/stream")
				|| lowerPath.endsWith("/events")
				|| lowerPath.contains("/images/")
				|| lowerPath.endsWith(".png")
				|| lowerPath.endsWith(".jpg")
				|| lowerPath.endsWith(".jpeg")
				|| lowerPath.endsWith(".gif")
				|| lowerPath.endsWith(".webp")
				|| lowerPath.endsWith(".ico")
				|| lowerPath.endsWith(".woff")
				|| lowerPath.endsWith(".woff2")) {
			return false;
		}
		String ae = req.getHeader("Accept-Encoding");
		return ae != null && ae.toLowerCase(Locale.ROOT).contains("gzip");
	}

	private static boolean isCompressibleContentType(String contentType, String path) {
		if (contentType != null && !contentType.isBlank()) {
			String base = contentType.split(";")[0].trim().toLowerCase(Locale.ROOT);
			if ("text/event-stream".equals(base)) {
				return false;
			}
			if (COMPRESSIBLE_TYPES.contains(base) || base.endsWith("+json")) {
				return true;
			}
			return false;
		}
		String lowerPath = path == null ? "" : path.toLowerCase(Locale.ROOT);
		return lowerPath.endsWith(".html")
				|| lowerPath.endsWith(".js")
				|| lowerPath.endsWith(".css")
				|| lowerPath.endsWith(".json")
				|| lowerPath.endsWith(".svg");
	}

	private static byte[] gzipCompress(byte[] raw) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(256, raw.length / 4));
		try (GZIPOutputStream gz = new GZIPOutputStream(out)) {
			gz.write(raw);
		}
		return out.toByteArray();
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
		private final HttpServletResponse rawResponse;
		private final NetworkTrafficTracker tracker;
		private final String partId;
		private final boolean internal;
		private final boolean bufferEnabled;
		private final String requestPath;
		private ByteArrayOutputStream buffer;
		private boolean switchedToRaw = false;
		private boolean finished = false;
		private long declaredContentLength = -1L;
		private CountingServletOutputStream wrappedOut;
		private PrintWriter writer;

		CountingResponseWrapper(HttpServletResponse response, NetworkTrafficTracker tracker, String partId, boolean internal, boolean bufferEnabled, String requestPath) {
			super(response);
			this.rawResponse = response;
			this.tracker = tracker;
			this.partId = partId;
			this.internal = internal;
			this.bufferEnabled = bufferEnabled;
			this.requestPath = requestPath;
			if (bufferEnabled) {
				this.buffer = new ByteArrayOutputStream(2048);
			}
		}

		private boolean isBufferingActive() {
			return bufferEnabled && !switchedToRaw && buffer != null;
		}

		private void switchToRawStream(boolean applyDeclaredLength) throws IOException {
			if (!bufferEnabled || switchedToRaw) {
				return;
			}
			switchedToRaw = true;
			if (applyDeclaredLength && declaredContentLength >= 0L && !rawResponse.isCommitted()) {
				rawResponse.setContentLengthLong(declaredContentLength);
			}
			byte[] pending = buffer != null ? buffer.toByteArray() : new byte[0];
			buffer = null;
			if (pending.length > 0) {
				ServletOutputStream rawOut = rawResponse.getOutputStream();
				rawOut.write(pending);
				tracker.recordTx(partId, pending.length, internal);
			}
		}

		@Override
		public void setContentType(String type) {
			super.setContentType(type);
			if (type != null && type.toLowerCase(Locale.ROOT).contains("text/event-stream") && isBufferingActive()) {
				try {
					switchToRawStream(false);
				} catch (IOException ignored) {
				}
			}
		}

		@Override
		public void setContentLength(int len) {
			setContentLengthLong(len);
		}

		@Override
		public void setContentLengthLong(long len) {
			if (isBufferingActive()) {
				declaredContentLength = len;
			} else {
				super.setContentLengthLong(len);
			}
		}

		@Override
		public void setHeader(String name, String value) {
			if ("Content-Length".equalsIgnoreCase(name) && isBufferingActive()) {
				try {
					declaredContentLength = Long.parseLong(value.trim());
				} catch (Exception ignored) {
				}
				return;
			}
			super.setHeader(name, value);
			if ("Content-Encoding".equalsIgnoreCase(name) && value != null && !value.isBlank() && isBufferingActive()) {
				try {
					switchToRawStream(true);
				} catch (IOException ignored) {
				}
			}
		}

		@Override
		public void addHeader(String name, String value) {
			if ("Content-Length".equalsIgnoreCase(name) && isBufferingActive()) {
				setHeader(name, value);
				return;
			}
			super.addHeader(name, value);
		}

		@Override
		public void sendRedirect(String location) throws IOException {
			if (isBufferingActive()) {
				buffer.reset();
				switchedToRaw = true;
			}
			super.sendRedirect(location);
		}

		@Override
		public void sendError(int sc) throws IOException {
			if (isBufferingActive()) {
				buffer.reset();
				switchedToRaw = true;
			}
			super.sendError(sc);
		}

		@Override
		public void sendError(int sc, String msg) throws IOException {
			if (isBufferingActive()) {
				buffer.reset();
				switchedToRaw = true;
			}
			super.sendError(sc, msg);
		}

		@Override
		public void resetBuffer() {
			if (isBufferingActive()) {
				buffer.reset();
				writer = null;
			} else {
				super.resetBuffer();
			}
		}

		@Override
		public void reset() {
			if (isBufferingActive()) {
				buffer.reset();
				declaredContentLength = -1L;
				writer = null;
			}
			super.reset();
		}

		@Override
		public ServletOutputStream getOutputStream() throws IOException {
			if (wrappedOut == null) {
				wrappedOut = new CountingServletOutputStream(this, rawResponse, tracker, partId, internal);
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
			if (isBufferingActive()) {
				String ct = rawResponse.getContentType();
				if (ct != null && ct.toLowerCase(Locale.ROOT).contains("text/event-stream")) {
					switchToRawStream(false);
					super.flushBuffer();
				}
				return;
			}
			super.flushBuffer();
		}

		void writeChunk(byte[] b, int off, int len) throws IOException {
			if (len <= 0) {
				return;
			}
			if (isBufferingActive()) {
				if (rawResponse.getStatus() != HttpServletResponse.SC_OK
						|| rawResponse.containsHeader("Content-Encoding")
						|| (buffer.size() + len) > MAX_GZIP_BUFFER_BYTES) {
					switchToRawStream(true);
				} else {
					buffer.write(b, off, len);
					return;
				}
			}
			ServletOutputStream rawOut = rawResponse.getOutputStream();
			rawOut.write(b, off, len);
			tracker.recordTx(partId, len, internal);
		}

		void finishResponse() throws IOException {
			if (finished) {
				return;
			}
			finished = true;
			if (writer != null) {
				writer.flush();
			}
			if (!isBufferingActive()) {
				return;
			}
			byte[] raw = buffer.toByteArray();
			buffer = null;
			switchedToRaw = true;
			if (raw.length == 0 || rawResponse.isCommitted()) {
				return;
			}
			boolean canGzip = rawResponse.getStatus() == HttpServletResponse.SC_OK
					&& raw.length >= GZIP_MIN_BYTES
					&& !rawResponse.containsHeader("Content-Encoding")
					&& isCompressibleContentType(rawResponse.getContentType(), requestPath);
			byte[] payload = raw;
			if (canGzip) {
				byte[] gz = gzipCompress(raw);
				if (gz.length < raw.length) {
					payload = gz;
					rawResponse.setHeader("Content-Encoding", "gzip");
					Collection<String> vary = rawResponse.getHeaders("Vary");
					boolean hasVaryAe = false;
					for (String v : vary) {
						if (v != null && v.toLowerCase(Locale.ROOT).contains("accept-encoding")) {
							hasVaryAe = true;
							break;
						}
					}
					if (!hasVaryAe) {
						rawResponse.addHeader("Vary", "Accept-Encoding");
					}
					String etag = rawResponse.getHeader("ETag");
					if (etag != null && etag.startsWith("\"")) {
						rawResponse.setHeader("ETag", "W/" + etag);
					}
					rawResponse.setContentLength(payload.length);
				} else if (declaredContentLength >= 0L) {
					rawResponse.setContentLengthLong(declaredContentLength);
				}
			} else if (declaredContentLength >= 0L) {
				rawResponse.setContentLengthLong(declaredContentLength);
			}
			ServletOutputStream rawOut = rawResponse.getOutputStream();
			rawOut.write(payload);
			tracker.recordTx(partId, payload.length, internal);
		}
	}

	private static final class CountingServletOutputStream extends ServletOutputStream {
		private final CountingResponseWrapper owner;
		private final HttpServletResponse rawResponse;
		private final NetworkTrafficTracker tracker;
		private final String partId;
		private final boolean internal;

		CountingServletOutputStream(
				CountingResponseWrapper owner,
				HttpServletResponse rawResponse,
				NetworkTrafficTracker tracker,
				String partId,
				boolean internal) {
			this.owner = owner;
			this.rawResponse = rawResponse;
			this.tracker = tracker;
			this.partId = partId;
			this.internal = internal;
		}

		@Override
		public boolean isReady() {
			return true;
		}

		@Override
		public void setWriteListener(WriteListener writeListener) {
			try {
				rawResponse.getOutputStream().setWriteListener(writeListener);
			} catch (IOException ignored) {
			}
		}

		@Override
		public void write(int b) throws IOException {
			owner.writeChunk(new byte[] { (byte) b }, 0, 1);
		}

		@Override
		public void write(byte[] b) throws IOException {
			if (b != null && b.length > 0) {
				owner.writeChunk(b, 0, b.length);
			}
		}

		@Override
		public void write(byte[] b, int off, int len) throws IOException {
			if (len > 0) {
				owner.writeChunk(b, off, len);
			}
		}

		@Override
		public void flush() throws IOException {
			if (!owner.isBufferingActive()) {
				rawResponse.getOutputStream().flush();
			}
		}

		@Override
		public void close() throws IOException {
			owner.finishResponse();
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
