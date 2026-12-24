package com.docchat;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Lets only DocChat's own page call the API from a browser. Scripts ignore this rule, so the limits matter more. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class WebConfig implements WebMvcConfigurer {

    private final String[] allowedOrigins;
    private final RegionRule regionRule;

    WebConfig(@Value("${docchat.allowed-origins}") String[] allowedOrigins, RegionRule regionRule) {
        this.allowedOrigins = allowedOrigins;
        this.regionRule = regionRule;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**").allowedOrigins(allowedOrigins).allowedMethods("GET", "POST", "DELETE")
                .allowedHeaders("Content-Type", "X-Session-Id", RegionRule.TIME_ZONE);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(regionRule).addPathPatterns("/api/**");
    }
}
