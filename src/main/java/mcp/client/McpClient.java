/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.client;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

import io.spring.streamsource.Source;

import mcp.McpException;
import mcp.McpRequest;
import mcp.schema.CallToolRequest;
import mcp.schema.CallToolResult;
import mcp.schema.ListToolsRequest;
import mcp.schema.ListToolsResult;
import mcp.schema.ListenRequest;
import mcp.schema.McpError;
import mcp.schema.McpMessage;
import mcp.schema.McpMethods;
import mcp.schema.Notification;
import mcp.schema.Request;
import mcp.schema.Result;

/**
 * Client that sends each request on its own and blocks the calling thread until the
 * server answers.
 */
public final class McpClient {

	private static final NotificationListener IGNORE_NOTIFICATIONS = notification -> {
	};

	private final McpClientTransport transport;

	private McpClient(McpClientTransport transport) {
		this.transport = transport;
	}

	/**
	 * Start building a client.
	 * @param transport the transport to send requests with
	 */
	public static Builder builder(McpClientTransport transport) {
		return new Builder(transport);
	}

	/**
	 * Prepare a {@code tools/list} request.
	 */
	public ListToolsSpec tools() {
		return new ListToolsSpec();
	}

	/**
	 * Prepare a {@code tools/call} request.
	 */
	public ToolSpec tool(String name) {
		return new ToolSpec(Objects.requireNonNull(name, "name must not be null"));
	}

	/**
	 * Prepare a {@code subscriptions/listen} request.
	 */
	public ListenSpec listen() {
		return new ListenSpec();
	}

	private <R extends Result> R call(String method, Request params, Class<R> resultType,
			NotificationListener listener) throws IOException, InterruptedException {

		// Leaving the block closes the answer, which cancels the request on the server
		// if it has not answered yet, as when the listener throws.
		try (Source<McpMessage> messages = this.transport.exchange(new McpRequest(method, params))) {
			while (messages.receiveNext()) {
				McpMessage message = messages.next();
				if (message instanceof Notification notification) {
					deliver(listener, notification);
				}
				else if (message instanceof Result result) {
					return bind(method, result, resultType);
				}
				else if (message instanceof McpError error) {
					throw new McpException(error);
				}
				else {
					throw unsupported(method, message);
				}
			}
		}
		throw new IOException("Server answered " + method + " without a result");
	}

	// McpMessage is open, so a transport can produce a type of its own.
	private static IllegalStateException unsupported(String method, McpMessage message) {
		return new IllegalStateException("Transport answered " + method + " with an unsupported message: " + message);
	}

	// The transport hands over schema objects, so binding a result to the type the
	// method answers with is a type check.
	private static <R extends Result> R bind(String method, Result result, Class<R> resultType) {
		if (!resultType.isInstance(result)) {
			throw new McpInvalidResultException(method, "The result of " + method + " is not a valid " +
					resultType.getSimpleName() + ": " + result.getClass().getSimpleName());
		}
		return resultType.cast(result);
	}

	private static void deliver(NotificationListener listener, Notification notification)
			throws IOException, InterruptedException {

		try {
			listener.onNotification(notification);
		}
		catch (IOException | InterruptedException | RuntimeException ex) {
			throw ex;
		}
		catch (Exception ex) {
			throw new NotificationListenerException(ex);
		}
	}


	/**
	 * A {@code tools/list} request to send.
	 */
	public final class ListToolsSpec {

		private NotificationListener notifications = IGNORE_NOTIFICATIONS;

		private ListToolsSpec() {
		}

		/**
		 * Set the listener for the notifications the server sends while it answers
		 * this request, such as its progress. Notifications are ignored by default.
		 */
		public ListToolsSpec notifications(NotificationListener listener) {
			this.notifications = Objects.requireNonNull(listener, "listener must not be null");
			return this;
		}

		/**
		 * Send the request and wait for the result, passing the notifications that
		 * arrive before it to the listener.
		 * @throws McpException if the server answers with an error
		 * @throws McpInvalidResultException if the server answers with a result that
		 * isn't valid for the method
		 * @throws IOException if the transport fails, or the answer ends without a
		 * result or error
		 * @throws NotificationListenerException if the listener throws a checked
		 * exception other than {@code IOException} and {@code InterruptedException},
		 * which, like any other exception it throws, cancels the request
		 */
		public ListToolsResult list() throws IOException, InterruptedException {
			return call(McpMethods.TOOLS_LIST, new ListToolsRequest(), ListToolsResult.class, this.notifications);
		}

	}


	/**
	 * A {@code tools/call} request to send.
	 */
	public final class ToolSpec {

		private final String name;

		private Map<String, Object> arguments = Map.of();

		private NotificationListener notifications = IGNORE_NOTIFICATIONS;

		private ToolSpec(String name) {
			this.name = name;
		}

		/**
		 * Set the arguments to call the tool with.
		 */
		public ToolSpec arguments(Map<String, Object> arguments) {
			this.arguments = arguments;
			return this;
		}

		/**
		 * Set the listener for the notifications the server sends while it answers
		 * this call, such as its progress. Notifications are ignored by default.
		 */
		public ToolSpec notifications(NotificationListener listener) {
			this.notifications = Objects.requireNonNull(listener, "listener must not be null");
			return this;
		}

		/**
		 * Call the tool and wait for the result, passing the notifications that
		 * arrive before it to the listener.
		 * @throws McpException if the server answers with an error
		 * @throws McpInvalidResultException if the server answers with a result that
		 * isn't valid for the method
		 * @throws IOException if the transport fails, or the answer ends without a
		 * result or error
		 * @throws NotificationListenerException if the listener throws a checked
		 * exception other than {@code IOException} and {@code InterruptedException},
		 * which, like any other exception it throws, cancels the request
		 */
		public CallToolResult call() throws IOException, InterruptedException {
			return McpClient.this.call(McpMethods.TOOLS_CALL, new CallToolRequest(this.name, this.arguments),
					CallToolResult.class, this.notifications);
		}

	}


	/**
	 * A {@code subscriptions/listen} request to send.
	 */
	public final class ListenSpec {

		private ListenSpec() {
		}

		/**
		 * Open the listen stream.
		 * @return the changes the server sends, which end when the server shuts down;
		 * closing it cancels the stream. Reading it throws {@link McpException} if the
		 * server answers with an error.
		 */
		public Source<Notification> open() {
			return new ListenSource(McpClient.this.transport.exchange(
					new McpRequest(McpMethods.SUBSCRIPTIONS_LISTEN, new ListenRequest())));
		}

	}


	private static final class ListenSource implements Source<Notification> {

		private final Source<McpMessage> messages;

		private @Nullable Notification next;

		private boolean ended;

		ListenSource(Source<McpMessage> messages) {
			this.messages = messages;
		}

		@Override
		public boolean receiveNext() throws IOException, InterruptedException {
			if (this.ended) {
				return false;
			}
			if (!this.messages.receiveNext()) {
				throw new IOException("Server ended " + McpMethods.SUBSCRIPTIONS_LISTEN + " without a result");
			}
			McpMessage message = this.messages.next();
			if (message instanceof Notification notification) {
				this.next = notification;
				return true;
			}
			if (message instanceof Result) {
				this.ended = true;
				return false;
			}
			if (message instanceof McpError error) {
				throw new McpException(error);
			}
			throw unsupported(McpMethods.SUBSCRIPTIONS_LISTEN, message);
		}

		@Override
		public Notification next() {
			Notification notification = this.next;
			if (notification == null) {
				throw new IllegalStateException("No notification received");
			}
			this.next = null;
			return notification;
		}

		@Override
		public void close() {
			this.messages.close();
		}

	}


	/**
	 * Builder for a {@link McpClient}.
	 */
	public static final class Builder {

		private final McpClientTransport transport;

		private Builder(McpClientTransport transport) {
			this.transport = transport;
		}

		/**
		 * Create the client.
		 */
		public McpClient build() {
			return new McpClient(this.transport);
		}

	}

}
