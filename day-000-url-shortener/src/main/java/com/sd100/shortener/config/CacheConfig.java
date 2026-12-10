package com.sd100.shortener.config;

import com.sd100.shortener.service.CacheFillHook;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class CacheConfig {
    @Bean
    CacheFillHook cacheFillHook() { return CacheFillHook.NOOP; }
}