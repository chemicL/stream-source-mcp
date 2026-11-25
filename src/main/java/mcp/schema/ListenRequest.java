/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.schema;

/**
 * The parameters of {@code subscriptions/listen}.
 */
public final class ListenRequest implements Request {

	@Override
	public boolean equals(Object other) {
		return (other instanceof ListenRequest);
	}

	@Override
	public int hashCode() {
		return ListenRequest.class.hashCode();
	}

	@Override
	public String toString() {
		return "ListenRequest[]";
	}

}
