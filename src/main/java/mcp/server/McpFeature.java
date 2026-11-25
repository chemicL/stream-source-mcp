/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.server;

import java.util.Set;

import mcp.McpException;
import mcp.McpRequest;

/**
 * Handles the requests for a set of JSON-RPC methods. {@link ToolsFeature} is the
 * feature for tools; implement this interface for other methods.
 */
public interface McpFeature {

	/**
	 * Return the JSON-RPC methods this feature handles.
	 */
	Set<String> methods();

	/**
	 * Handle a request for one of the {@link #methods()}.
	 * @throws McpException to answer with that error
	 * @throws Exception to answer with an internal error
	 */
	McpResponse<?> handle(McpRequest request) throws Exception;

}
