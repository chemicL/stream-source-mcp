/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.client;

import io.spring.streamsource.Source;

import mcp.McpRequest;
import mcp.schema.McpMessage;

/**
 * Sends a request to the server and receives its answer.
 */
@FunctionalInterface
public interface McpClientTransport {

	/**
	 * Send a request and return its answer.
	 * @return the messages the server answers with: any notifications, then a result
	 * or error; closing it cancels the request
	 */
	Source<McpMessage> exchange(McpRequest request);

}
