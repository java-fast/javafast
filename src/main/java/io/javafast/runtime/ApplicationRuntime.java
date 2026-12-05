package io.javafast.runtime;

import io.javafast.JavaFastRuntime;
import io.javafast.config.AppData;
import io.javafast.config.ServerConfig;
import io.javafast.internal.DefaultRouting;

/**
 * Runtime that is allowed to expose in {@link JavaFastRuntime}
 */
public interface ApplicationRuntime {

    AppData appData();

    DefaultRouting routing();

    ServerConfig serverConfig();

    // possibly we expose more config to the runtime in the feature

}
