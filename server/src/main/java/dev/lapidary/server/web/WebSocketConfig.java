package dev.lapidary.server.web;

import dev.lapidary.net.Protocol;
import dev.lapidary.server.LapidaryProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

/**
 * Serves games at {@code /play/<code>}. Only the game's own client and pages from this server may
 * connect: browsers send their page's origin, which must be this server's, and the desktop client
 * sends none.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSocket
class WebSocketConfig implements WebSocketConfigurer {

    private final PlayHandler handler;

    WebSocketConfig(PlayHandler handler) {
        this.handler = handler;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, PlayHandler.PATH + "*");
    }

    /** Limits message sizes to the protocol's and drops connections that stop answering pings. */
    @Bean
    ServletServerContainerFactoryBean webSocketContainer(LapidaryProperties properties) {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        container.setMaxTextMessageBufferSize(Protocol.MAX_LINE * 4); // UTF-8 takes up to 4 bytes a character
        container.setMaxBinaryMessageBufferSize(1024);
        container.setMaxSessionIdleTimeout(properties.pingInterval().multipliedBy(3).toMillis());
        return container;
    }
}
