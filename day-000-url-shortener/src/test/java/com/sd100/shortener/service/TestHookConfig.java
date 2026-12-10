package com.sd100.shortener.service;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
class TestHookConfig {
    @Bean
    @Primary
    SwitchableHook switchableHook() { return new SwitchableHook(); }
}
