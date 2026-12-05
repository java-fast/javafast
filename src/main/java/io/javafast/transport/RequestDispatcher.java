package io.javafast.transport;

public interface RequestDispatcher {

    void dispatch(SocketInfo socket, TransportBuffer.Writer writer) throws Exception;

}
