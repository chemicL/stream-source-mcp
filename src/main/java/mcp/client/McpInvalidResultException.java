/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.client;

/**
 * The server answered with a result the call can't accept, such as one that isn't
 * valid for the method.
 */
public class McpInvalidResultException extends RuntimeException {

	private final String method;

	/**
	 * Create an exception for a result of the given method.
	 */
	public McpInvalidResultException(String method, String message) {
		super(message);
		this.method = method;
	}

	/**
	 * Return the method the result answered.
	 */
	public String method() {
		return this.method;
	}

}
