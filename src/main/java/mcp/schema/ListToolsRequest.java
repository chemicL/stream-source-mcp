/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.schema;

/**
 * The parameters of {@code tools/list}.
 */
public final class ListToolsRequest implements Request {

	@Override
	public boolean equals(Object other) {
		return (other instanceof ListToolsRequest);
	}

	@Override
	public int hashCode() {
		return ListToolsRequest.class.hashCode();
	}

	@Override
	public String toString() {
		return "ListToolsRequest[]";
	}

}
