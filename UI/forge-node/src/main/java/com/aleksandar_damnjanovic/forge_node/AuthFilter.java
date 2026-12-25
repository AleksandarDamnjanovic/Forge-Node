package com.aleksandar_damnjanovic.forge_node;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AuthFilter extends OncePerRequestFilter {

	private final TokenService tokenService;
	private final AuConfigController auConfigController;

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

		// Never expose internal backend scripts or credential configs over HTTP
		if (path.endsWith(".conf") || path.endsWith(".py")) {
			response.setStatus(HttpServletResponse.SC_FORBIDDEN);
			response.setContentType(MediaType.APPLICATION_JSON_VALUE);
			response.getOutputStream().write("{\"ok\":false,\"error\":\"Forbidden\"}".getBytes(StandardCharsets.UTF_8));
			return;
		}

		if (isPublicPath(path)
				|| path.startsWith("/api/delegate/")
				|| path.startsWith("/api/numpads/public/")
				|| path.startsWith("/api/u/")
				|| path.equals("/u")
				|| path.startsWith("/u/")) {
			filterChain.doFilter(request, response);
			return;
		}

		// Allow local AAU process to notify StreamerController and MonitorController
		if ("/api/streamer/internal/channel".equals(path) || "/api/monitor/internal/event".equals(path)) {
			String addr = request.getRemoteAddr();
			if ("127.0.0.1".equals(addr) || "0:0:0:0:0:0:0:1".equals(addr) || "::1".equals(addr)) {
				filterChain.doFilter(request, response);
				return;
			}
		}

		// Allow AI skill / API key authentication on /api/au/command
		if ("/api/au/command".equals(path)) {
			String apiKey = extractApiKey(request);
			if (apiKey != null && auConfigController.isValidApiKey(apiKey)) {
				filterChain.doFilter(request, response);
				return;
			}
		}

		String token = AuthController.extractToken(request);
		String subject = tokenService.validateAndGetSubject(token);

		if (subject == null) {
			if (path.startsWith("/api/")) {
				response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
				response.setContentType(MediaType.APPLICATION_JSON_VALUE);
				response.getOutputStream().write("{\"ok\":false,\"error\":\"Unauthorized\"}".getBytes(StandardCharsets.UTF_8));
			} else {
				response.sendRedirect("/login.html");
			}
			return;
		}

		filterChain.doFilter(request, response);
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
