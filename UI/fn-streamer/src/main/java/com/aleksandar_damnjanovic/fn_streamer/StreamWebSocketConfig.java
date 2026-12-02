package com.aleksandar_damnjanovic.fn_streamer;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class StreamWebSocketConfig implements WebSocketConfigurer {

	private final StreamWebSocketHandler handler;

	public StreamWebSocketConfig(StreamWebSocketHandler handler) {
		this.handler = handler;
	}

	@Override
	public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
		registry.addHandler(handler, "/ws/ingest/**", "/ws/feed/**")
				.setAllowedOriginPatterns("*");
	}
}
