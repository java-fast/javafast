package io.javafast.transport;

import java.net.InetSocketAddress;

public record SocketInfo(InetSocketAddress remoteAddress, boolean trustedProxy) {
}
