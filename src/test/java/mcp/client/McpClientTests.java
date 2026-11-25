/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.client;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

import io.spring.streamsource.Source;
import io.spring.streamsource.task.Producer;

import mcp.McpException;
import mcp.McpRequest;
import mcp.TestThreads;
import mcp.schema.CallToolRequest;
import mcp.schema.CallToolResult;
import mcp.schema.ListToolsRequest;
import mcp.schema.ListToolsResult;
import mcp.schema.ListenRequest;
import mcp.schema.ListenResult;
import mcp.schema.McpError;
import mcp.schema.McpMessage;
import mcp.schema.McpMethods;
import mcp.schema.Notification;
import mcp.schema.ProgressNotification;
import mcp.schema.ToolsListChangedNotification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIOException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class McpClientTests {

	private final List<McpRequest> sent = new ArrayList<>();

	private McpClientTransport answering(Producer<McpMessage> script) {
		return request -> {
			this.sent.add(request);
			return TestThreads.sourceTask(script).start();
		};
	}

	private McpClient client(Producer<McpMessage> script) {
		return McpClient.builder(answering(script)).build();
	}

	// -- tools/list -----------------------------------------------------------

	@Test
	void listToolsSendsTheRequestAndReturnsTheResult() throws Exception {
		McpClient client = client(sink -> sink.send(new ListToolsResult(List.of("echo"))));

		assertThat(client.tools().list().tools()).containsExactly("echo");
		assertThat(this.sent).singleElement().satisfies(request -> {
			assertThat(request.method()).isEqualTo(McpMethods.TOOLS_LIST);
			assertThat(request.params()).isEqualTo(new ListToolsRequest());
		});
	}

	// -- tools/call -----------------------------------------------------------

	@Test
	void callToolSendsTheNameAndArgumentsAndReturnsTheResult() throws Exception {
		McpClient client = client(sink -> sink.send(new CallToolResult("echo: hello")));

		CallToolResult result = client.tool("echo").arguments(Map.of("text", "hello")).call();

		assertThat(result.text()).isEqualTo("echo: hello");
		assertThat(this.sent).singleElement().satisfies(request -> {
			assertThat(request.method()).isEqualTo(McpMethods.TOOLS_CALL);
			assertThat(request.params()).isEqualTo(new CallToolRequest("echo", Map.of("text", "hello")));
		});
	}

	@Test
	void callToolPassesNotificationsToTheListenerBeforeReturning() throws Exception {
		McpClient client = client(sink -> {
			sink.send(new ProgressNotification(1, 3.0, null));
			sink.send(new ProgressNotification(2, 3.0, null));
			sink.send(new ProgressNotification(3, 3.0, null));
			sink.send(new CallToolResult("done"));
		});

		List<Notification> notifications = new ArrayList<>();
		CallToolResult result = client.tool("slow").notifications(notifications::add).call();

		assertThat(result).isEqualTo(new CallToolResult("done"));
		assertThat(notifications).containsExactly(new ProgressNotification(1, 3.0, null),
				new ProgressNotification(2, 3.0, null), new ProgressNotification(3, 3.0, null));
	}

	@Test
	void callToolPassesNotificationsOnlyToTheListenerOfThatCall() throws Exception {
		McpClient client = client(sink -> {
			sink.send(new ProgressNotification(1));
			sink.send(new CallToolResult("done"));
		});
		List<Notification> first = new ArrayList<>();
		List<Notification> second = new ArrayList<>();

		client.tool("slow").notifications(first::add).call();
		client.tool("slow").call();
		client.tool("slow").notifications(second::add).call();

		assertThat(first).containsExactly(new ProgressNotification(1));
		assertThat(second).containsExactly(new ProgressNotification(1));
	}

	@Test
	void listenerExceptionCancelsTheRequestAndIsRethrown() throws Exception {
		AtomicBoolean interrupted = new AtomicBoolean();
		McpClient client = client(sink -> {
			sink.send(new ProgressNotification(1));
			try {
				Thread.sleep(Long.MAX_VALUE);
			}
			catch (InterruptedException ex) {
				interrupted.set(true);
				throw ex;
			}
		});

		assertThatIOException()
				.isThrownBy(() -> client.tool("slow").notifications(notification -> {
					throw new IOException("progress display gone");
				}).call())
				.withMessage("progress display gone");
		assertThat(interrupted).as("request cancelled").isTrue();
	}

	@Test
	void listenerInterruptedExceptionIsRethrown() {
		McpClient client = client(sink -> {
			sink.send(new ProgressNotification(1));
			sink.send(new CallToolResult("done"));
		});

		assertThatExceptionOfType(InterruptedException.class)
				.isThrownBy(() -> client.tool("slow").notifications(notification -> {
					throw new InterruptedException("stop");
				}).call())
				.withMessage("stop");
	}

	@Test
	void listenerCheckedExceptionIsWrapped() {
		McpClient client = client(sink -> {
			sink.send(new ProgressNotification(1));
			sink.send(new CallToolResult("done"));
		});
		Exception failure = new TimeoutException("too slow");

		assertThatExceptionOfType(NotificationListenerException.class)
				.isThrownBy(() -> client.tool("slow").notifications(notification -> {
					throw failure;
				}).call())
				.withCause(failure);
	}

	@Test
	void callToolThrowsTheErrorTheServerAnswersWith() {
		McpClient client = client(sink -> {
			sink.send(new ProgressNotification(1));
			sink.send(new McpError(McpError.INVALID_PARAMS, "Unknown tool: echo"));
		});

		assertThatExceptionOfType(McpException.class)
				.isThrownBy(() -> client.tool("echo").call())
				.withMessage("Unknown tool: echo")
				.satisfies(ex -> assertThat(ex.code()).isEqualTo(McpError.INVALID_PARAMS));
	}

	@Test
	void callToolRejectsAResultOfAnotherType() {
		McpClient client = client(sink -> sink.send(new ListToolsResult(List.of())));

		assertThatExceptionOfType(McpInvalidResultException.class)
				.isThrownBy(() -> client.tool("echo").call())
				.withMessage("The result of tools/call is not a valid CallToolResult: ListToolsResult")
				.satisfies(ex -> assertThat(ex.method()).isEqualTo(McpMethods.TOOLS_CALL));
	}

	@Test
	void callToolCancelsTheRequestOnceTheResultArrives() throws Exception {
		AtomicBoolean interrupted = new AtomicBoolean();
		McpClient client = client(sink -> {
			sink.send(new CallToolResult("done"));
			try {
				Thread.sleep(Long.MAX_VALUE);
			}
			catch (InterruptedException ex) {
				interrupted.set(true);
				throw ex;
			}
		});

		assertThat(client.tool("echo").call()).isEqualTo(new CallToolResult("done"));
		assertThat(interrupted).isTrue();
	}

	@Test
	void callToolRejectsAMessageThatIsNotANotificationResultOrError() {
		McpMessage unsupported = new McpMessage() {
		};
		McpClient client = client(sink -> sink.send(unsupported));

		assertThatIllegalStateException()
				.isThrownBy(() -> client.tool("echo").call())
				.withMessageStartingWith("Transport answered tools/call with an unsupported message");
	}

	@Test
	void callToolFailsWhenTheAnswerEndsWithoutAResult() {
		McpClient client = client(sink -> sink.send(new ProgressNotification(1)));

		assertThatIOException()
				.isThrownBy(() -> client.tool("echo").call())
				.withMessage("Server answered tools/call without a result");
	}

	@Test
	void callToolPropagatesATransportFailure() {
		McpClient client = client(sink -> {
			sink.send(new ProgressNotification(1));
			throw new IOException("connection reset by peer");
		});

		assertThatIOException()
				.isThrownBy(() -> client.tool("echo").call())
				.withMessage("connection reset by peer");
	}

	// -- subscriptions/listen -------------------------------------------------

	@Test
	void listenReturnsTheChangesUntilTheServerEndsTheStream() throws Exception {
		McpClient client = client(sink -> {
			sink.send(new ToolsListChangedNotification());
			sink.send(new ToolsListChangedNotification());
			sink.send(new ListenResult());
		});

		List<Notification> changes = new ArrayList<>();
		try (Source<Notification> notifications = client.listen().open()) {
			while (notifications.receiveNext()) {
				changes.add(notifications.next());
			}
			assertThat(notifications.receiveNext()).isFalse();
		}

		assertThat(changes).containsExactly(new ToolsListChangedNotification(), new ToolsListChangedNotification());
		assertThat(this.sent).singleElement().satisfies(request -> {
			assertThat(request.method()).isEqualTo(McpMethods.SUBSCRIPTIONS_LISTEN);
			assertThat(request.params()).isEqualTo(new ListenRequest());
		});
	}

	@Test
	void listenThrowsTheErrorTheServerAnswersWith() throws Exception {
		McpClient client = client(sink -> sink.send(new McpError(McpError.METHOD_NOT_FOUND, "Method not found")));

		try (Source<Notification> listen = client.listen().open()) {
			assertThatExceptionOfType(McpException.class).isThrownBy(listen::receiveNext).withMessage("Method not found");
		}
	}

	@Test
	void closingTheListenStreamCancelsTheRequest() throws Exception {
		AtomicBoolean interrupted = new AtomicBoolean();
		McpClient client = client(sink -> {
			sink.send(new ToolsListChangedNotification());
			try {
				Thread.sleep(Long.MAX_VALUE);
			}
			catch (InterruptedException ex) {
				interrupted.set(true);
				throw ex;
			}
		});

		try (Source<Notification> listen = client.listen().open()) {
			assertThat(listen.receiveNext()).isTrue();
			assertThat(listen.next()).isEqualTo(new ToolsListChangedNotification());
		}

		assertThat(interrupted).isTrue();
	}

}
