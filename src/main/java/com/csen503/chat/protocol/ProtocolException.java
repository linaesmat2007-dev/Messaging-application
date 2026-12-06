package com.csen503.chat.protocol;

/** Thrown by a ProtocolCodec when incoming text does not follow the protocol rules. */
public class ProtocolException extends Exception {

    public ProtocolException(String reason) {
        super(reason);
    }
}