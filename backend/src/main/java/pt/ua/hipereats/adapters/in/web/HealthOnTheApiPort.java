package pt.ua.hipereats.adapters.in.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Keeps {@code /actuator/health} on the port of the API (HE-478). Actuator has a port of its own, so
 * that the metrics are not public, but Docker Compose, the deployments and the documentation ask
 * for the health on the port of the API. Spring Boot can add it there only at a path of one segment
 * ({@code /healthz}, see {@code application.properties}), so this forwards to it.
 */
@Configuration
class HealthOnTheApiPort implements WebMvcConfigurer {

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addViewController("/actuator/health").setViewName("forward:/healthz");
    }
}
