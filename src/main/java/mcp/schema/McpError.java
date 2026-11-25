/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.schema;

import java.util.Objects;

/**
 * The error answer to a request, which ends it.
 */
public final class McpError implements McpMessage {

	/**
	 * The JSON-RPC code for parameters that the method does not accept.
	 */
	public static final int INVALID_PARAMS = -32602;

	/**
	 * The JSON-RPC code for a method that the server does not handle.
	 */
	public static final int METHOD_NOT_FOUND = -32601;

	/**
	 * The JSON-RPC code for a failure on the server.
	 */
	public static final int INTERNAL_ERROR = -32603;

	private final int code;

	private final String message;

	/**
	 * Create an error with the given JSON-RPC code and message.
	 */
	public McpError(int code, String message) {
		this.code = code;
		this.message = Objects.requireNonNull(message, "message must not be null");
	}

	/**
	 * Return the JSON-RPC error code.
	 */
	public int code() {
		return this.code;
	}

	/**
	 * Return the description of the error.
	 */
	public String message() {
		return this.message;
	}

	@Override
	public boolean equals(Object other) {
		return (other instanceof McpError that && this.code == that.code && this.message.equals(that.message));
	}

	@Override
	public int hashCode() {
		return Objects.hash(this.code, this.message);
	}

	@Override
	public String toString() {
		return "McpError[code=" + this.code + ", message=" + this.message + "]";
	}

}
