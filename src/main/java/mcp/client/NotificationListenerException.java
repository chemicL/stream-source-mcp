/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.client;

/**
 * Carries a checked exception, other than {@link java.io.IOException} and
 * {@link InterruptedException}, that a {@link NotificationListener} threw to stop
 * processing an answer.
 */
public class NotificationListenerException extends RuntimeException {

	/**
	 * Create an exception for the given exception that the listener threw.
	 */
	public NotificationListenerException(Exception cause) {
		super(cause.getMessage(), cause);
	}

}
