/*
 * Copyright 2026-present the original author or authors.
 */

package mcp;

import java.util.Objects;

import mcp.schema.Request;

/**
 * A request sent from client to server.
 */
public final class McpRequest {

	private final String method;

	private final Request params;

	/**
	 * Create a request for the given method.
	 * @param method the JSON-RPC method, which the Streamable HTTP transport also sends
	 * as the {@code Mcp-Method} header
	 * @param params the request parameters
	 */
	public McpRequest(String method, Request params) {
		this.method = Objects.requireNonNull(method, "method must not be null");
		this.params = Objects.requireNonNull(params, "params must not be null");
	}

	/**
	 * Return the JSON-RPC method.
	 */
	public String method() {
		return this.method;
	}

	/**
	 * Return the request parameters.
	 */
	public Request params() {
		return this.params;
	}

	@Override
	public String toString() {
		return "McpRequest[method=" + this.method + ", params=" + this.params + "]";
	}

}
