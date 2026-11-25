/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.server;

import java.io.IOException;

import mcp.schema.Notification;

/**
 * Sends notifications to the client from a {@link McpResponse.Body} while it
 * runs, ahead of the result.
 */
@FunctionalInterface
public interface McpNotifier {

	/**
	 * Send a notification, blocking while the client is not keeping up.
	 * @throws InterruptedException if the request is cancelled while sending
	 */
	void notify(Notification notification) throws IOException, InterruptedException;

}
