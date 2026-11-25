/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.schema;

/**
 * The JSON-RPC methods the client and server exchange.
 */
public final class McpMethods {

	/**
	 * Lists the tools of the server.
	 */
	public static final String TOOLS_LIST = "tools/list";

	/**
	 * Calls a tool.
	 */
	public static final String TOOLS_CALL = "tools/call";

	/**
	 * Opens a stream of the changes on the server.
	 */
	public static final String SUBSCRIPTIONS_LISTEN = "subscriptions/listen";

	private McpMethods() {
	}

}
