package com.aleksandar_damnjanovic.fn_streamer;

import jakarta.servlet.ServletContext;
import jakarta.websocket.server.ServerContainer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.web.context.ServletContextAware;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class StreamWebSocketConfig implements WebSocketConfigurer, ServletContextAware {

	private static final Logger log = LoggerFactory.getLogger(StreamWebSocketConfig.class);
	public static final int MAX_BINARY_MESSAGE_BYTES = 32 * 1024 * 1024;
	public static final int MAX_TEXT_MESSAGE_BYTES = 2 * 1024 * 1024;

	private final StreamWebSocketHandler handler;
	private ServletContext servletContext;

	public StreamWebSocketConfig(StreamWebSocketHandler handler) {
		this.handler = handler;
	}

	@Override
	public void setServletContext(ServletContext servletContext) {
		this.servletContext = servletContext;
	}

	@Override
	public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
		registry.addHandler(handler, "/ws/ingest/**", "/ws/feed/**")
				.setAllowedOriginPatterns("*");
	}

	@EventListener(ApplicationReadyEvent.class)
	public void ensureServerContainerLimits() {
		if (servletContext == null) {
			return;
		}
		Object attr = servletContext.getAttribute("jakarta.websocket.server.ServerContainer");
		if (attr instanceof ServerContainer container) {
			int prevBinary = container.getDefaultMaxBinaryMessageBufferSize();
			int prevText = container.getDefaultMaxTextMessageBufferSize();
			container.setDefaultMaxBinaryMessageBufferSize(MAX_BINARY_MESSAGE_BYTES);
			container.setDefaultMaxTextMessageBufferSize(MAX_TEXT_MESSAGE_BYTES);
			container.setDefaultMaxSessionIdleTimeout(0L);
			log.info("WebSocket ServerContainer limits updated: binary {} -> {} bytes, text {} -> {} bytes",
					prevBinary, container.getDefaultMaxBinaryMessageBufferSize(),
					prevText, container.getDefaultMaxTextMessageBufferSize());
		} else {
			log.debug("WebSocket ServerContainer not present on ServletContext ({})", attr);
		}
	}
}
