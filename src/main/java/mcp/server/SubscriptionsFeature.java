/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.server;

import java.util.Set;

import mcp.McpException;
import mcp.McpRequest;
import mcp.schema.ListenRequest;
import mcp.schema.McpError;
import mcp.schema.McpMethods;

/**
 * Serves {@code subscriptions/listen} from a {@link McpChangeFeed}.
 */
final class SubscriptionsFeature implements McpFeature {

	private final McpChangeFeed feed;

	SubscriptionsFeature(McpChangeFeed feed) {
		this.feed = feed;
	}

	@Override
	public Set<String> methods() {
		return Set.of(McpMethods.SUBSCRIPTIONS_LISTEN);
	}

	@Override
	public McpResponse<?> handle(McpRequest request) {
		if (!(request.params() instanceof ListenRequest)) {
			throw new McpException(McpError.INVALID_PARAMS, "Invalid params for " + request.method());
		}
		return McpResponse.streaming(this.feed::listen);
	}

}
