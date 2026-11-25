/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.schema;

/**
 * The result that ends a {@code subscriptions/listen} stream, sent when the server
 * shuts down.
 */
public final class ListenResult implements Result {

	@Override
	public boolean equals(Object other) {
		return (other instanceof ListenResult);
	}

	@Override
	public int hashCode() {
		return ListenResult.class.hashCode();
	}

	@Override
	public String toString() {
		return "ListenResult[]";
	}

}
