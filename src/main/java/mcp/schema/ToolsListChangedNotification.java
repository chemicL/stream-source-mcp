/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.schema;

/**
 * {@code notifications/tools/list_changed}: the server's tools have changed.
 */
public final class ToolsListChangedNotification implements Notification {

	@Override
	public boolean equals(Object other) {
		return (other instanceof ToolsListChangedNotification);
	}

	@Override
	public int hashCode() {
		return ToolsListChangedNotification.class.hashCode();
	}

	@Override
	public String toString() {
		return "ToolsListChangedNotification[]";
	}

}
