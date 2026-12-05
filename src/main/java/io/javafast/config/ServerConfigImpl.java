package io.javafast.config;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ServerConfigImpl implements ServerConfig {

    public List<String> trustedProxies = Collections.emptyList();

    public void trustedProxies(String... trustedProxies) {
        this.trustedProxies = Arrays.asList(trustedProxies);
    }

    @Override
    public List<String> trustedProxies() {
        return List.copyOf(this.trustedProxies);
    }
}
