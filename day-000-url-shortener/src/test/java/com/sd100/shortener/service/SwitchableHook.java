package com.sd100.shortener.service;

public class SwitchableHook implements CacheFillHook {
    // volatile: the test thread sets it, the reader thread reads it.
    // Without volatile, the reader might keep seeing the old NOOP.
    private volatile CacheFillHook delegate = NOOP;

    /** Plug in a behaviour for the current test. */
    public void set(CacheFillHook hook) {
        this.delegate = hook;
    }

    /** Unplug: back to doing nothing. Call after every test. */
    public void reset() {
        this.delegate = NOOP;
    }

    /** UrlService calls this; we pass it on to whatever is plugged in. */
    @Override
    public void beforeCacheFill(String code) {
        delegate.beforeCacheFill(code);
    }
}