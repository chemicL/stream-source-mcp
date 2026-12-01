/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.server;

import java.util.HashMap;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import io.spring.streamsource.task.Producer;

import mcp.McpException;
import mcp.McpRequest;
import mcp.schema.McpError;
import mcp.schema.McpMessage;

/**
 * Dispatches each request to the {@link McpFeature} registered for its method, and
 * answers it on its own, with no session.
 */
public final class McpServer {

	private final Map<String, McpFeature> features;

	private final @Nullable McpChangeFeed changeFeed;

	private McpServer(Map<String, McpFeature> features, @Nullable McpChangeFeed changeFeed) {
		this.features = Map.copyOf(features);
		this.changeFeed = changeFeed;
	}

	/**
	 * Start building a server.
	 */
	public static Builder builder() {
		return new Builder();
	}

	/**
	 * End open {@code subscriptions/listen} streams with a result. Requests are still
	 * answered, but listen streams opened from now on end at once.
	 */
	public void closeGracefully() {
		if (this.changeFeed != null) {
			this.changeFeed.close();
		}
	}

	/**
	 * Handle a request on the calling thread, which returns once the feature has
	 * answered with a result, an error, or a stream that the transport then writes.
	 * @return the response for the transport to send
	 */
	public McpTransportResponse handle(McpRequest request) {
		McpFeature feature = this.features.get(request.method());
		if (feature == null) {
			return McpTransportResponse.error(
					new McpError(McpError.METHOD_NOT_FOUND, "Method not found: " + request.method()));
		}
		McpResponse<?> response;
		try {
			response = feature.handle(request);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			return McpTransportResponse.error(toError(ex));
		}
		catch (Exception ex) {
			return McpTransportResponse.error(toError(ex));
		}
		if (response instanceof McpResponse.Result<?> result) {
			return McpTransportResponse.result(result.result());
		}
		if (response instanceof McpResponse.Streaming<?> streaming) {
			return McpTransportResponse.streaming(stream(streaming.body()));
		}
		throw new IllegalStateException("Unsupported response: " + response);
	}

	private static Producer<McpMessage> stream(McpResponse.Body<?> body) {
		return sink -> {
			McpMessage last;
			try {
				last = body.run(sink::send);
			}
			catch (InterruptedException ex) {
				// Interrupted: the stream is being stopped, so no error is sent.
				throw ex;
			}
			catch (Exception ex) {
				// The stream has started, so a failure can only be reported in-band. A
				// failure of the sink means the client has gone, and sending the error
				// to it fails in turn.
				last = toError(ex);
			}
			sink.send(last);
		};
	}

	private static McpError toError(Exception ex) {
		return (ex instanceof McpException mcpException ? mcpException.toError() :
				new McpError(McpError.INTERNAL_ERROR, String.valueOf(ex.getMessage())));
	}


	/**
	 * Builder for a {@link McpServer}.
	 */
	public static final class Builder {

		private final Map<String, McpFeature> features = new HashMap<>();

		private @Nullable McpChangeFeed changeFeed;

		private Builder() {
		}

		/**
		 * Register a feature for its methods.
		 * @throws IllegalArgumentException if another feature handles one of its methods
		 */
		public Builder feature(McpFeature feature) {
			for (String method : feature.methods()) {
				if (this.features.putIfAbsent(method, feature) != null) {
					throw new IllegalArgumentException("Method " + method + " is handled by more than one feature");
				}
			}
			return this;
		}

		/**
		 * Serve {@code subscriptions/listen} from the given feed.
		 */
		public Builder subscriptions(McpChangeFeed changeFeed) {
			feature(new SubscriptionsFeature(changeFeed));
			this.changeFeed = changeFeed;
			return this;
		}

		/**
		 * Create the server.
		 */
		public McpServer build() {
			return new McpServer(this.features, this.changeFeed);
		}

	}

}
