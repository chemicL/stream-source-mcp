/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.server;

import java.util.Objects;

import mcp.schema.CallToolRequest;
import mcp.schema.CallToolResult;

/**
 * A tool: its name and the handler that answers calls to it.
 */
public final class McpTool {

	private final String name;

	private final Handler handler;

	private McpTool(String name, Handler handler) {
		this.name = Objects.requireNonNull(name, "name must not be null");
		this.handler = Objects.requireNonNull(handler, "handler must not be null");
	}

	/**
	 * Create a tool with the given name, whose calls the handler answers.
	 */
	public static McpTool of(String name, Handler handler) {
		return new McpTool(name, handler);
	}

	/**
	 * Return the name that clients call the tool by.
	 */
	public String name() {
		return this.name;
	}

	/**
	 * Return the handler that answers calls to the tool.
	 */
	public Handler handler() {
		return this.handler;
	}


	/**
	 * Answers calls to a tool.
	 */
	@FunctionalInterface
	public interface Handler {

		/**
		 * Answer a call to the tool.
		 * @throws mcp.McpException to answer with that error
		 * @throws Exception to answer with an internal error
		 */
		McpResponse<CallToolResult> call(CallToolRequest request) throws Exception;

	}

}
