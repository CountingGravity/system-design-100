package com.sd100.shortener.service;


public interface CacheFillHook {
    void beforeCacheFill(String code);

    CacheFillHook NOOP = code -> {};
}

