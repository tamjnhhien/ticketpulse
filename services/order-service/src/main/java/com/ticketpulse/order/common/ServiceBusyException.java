package com.ticketpulse.order.common;

/** The request could not get its turn (e.g. lock contention); the client should retry shortly. */
public class ServiceBusyException extends RuntimeException {

    public ServiceBusyException(String message) {
        super(message);
    }
}
