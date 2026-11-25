/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.client;

import mcp.schema.Notification;

/**
 * Receives the notifications the server sends while it answers a request.
 *
 * <p>The listener is called on the thread that sent the request, one notification at
 * a time and in order, and the request waits while it runs. If it throws, the client
 * stops reading the answer, cancels the request, and rethrows the exception to the
 * caller. A listener that can recover from an exception catches it instead.
 */
@FunctionalInterface
public interface NotificationListener {

	/**
	 * Called for each notification, in the order the server sent them.
	 * @throws Exception to stop processing the answer and cancel the request
	 */
	void onNotification(Notification notification) throws Exception;

}
