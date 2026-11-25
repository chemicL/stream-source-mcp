/*
 * Copyright 2026-present the original author or authors.
 */

package mcp;

import mcp.schema.McpError;

/**
 * An error that answers a request: thrown by the client when the server answers
 * with one, and by server handlers to answer with one.
 */
public class McpException extends RuntimeException {

	private final McpError error;

	/**
	 * Create an exception for an error with the given JSON-RPC code and message.
	 */
	public McpException(int code, String message) {
		this(new McpError(code, message));
	}

	/**
	 * Create an exception for the given error.
	 */
	public McpException(McpError error) {
		super(error.message());
		this.error = error;
	}

	/**
	 * Return the JSON-RPC error code.
	 */
	public int code() {
		return this.error.code();
	}

	/**
	 * Return this exception as the error to answer with.
	 */
	public McpError toError() {
		return this.error;
	}

}
