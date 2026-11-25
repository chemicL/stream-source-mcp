/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.server;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

import io.spring.streamsource.Source;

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
import mcp.schema.ProgressNotification;
import mcp.schema.ToolsListChangedNotification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class McpServerTests {

	private static final McpRequest LIST_TOOLS = new McpRequest(McpMethods.TOOLS_LIST, new ListToolsRequest());

	private static final McpRequest LISTEN = new McpRequest(McpMethods.SUBSCRIPTIONS_LISTEN, new ListenRequest());

	private static McpRequest callTool(String name) {
		return new McpRequest(McpMethods.TOOLS_CALL, new CallToolRequest(name, Map.of("text", "hello")));
	}

	private static McpServer serverWith(McpTool... tools) {
		return TestThreads.serverBuilder().feature(ToolsFeature.of(tools)).build();
	}

	private static List<McpMessage> drain(Source<McpMessage> source) throws Exception {
		try (source) {
			List<McpMessage> messages = new ArrayList<>();
			while (source.receiveNext()) {
				messages.add(source.next());
			}
			return messages;
		}
	}

	// -- tools: request/response ----------------------------------------------

	@Test
	void listToolsAnswersWithTheToolNames() {
		McpServer server = serverWith(
				McpTool.of("echo", request -> McpResponse.result(new CallToolResult(""))),
				McpTool.of("add", request -> McpResponse.result(new CallToolResult(""))));

		assertThat(server.handle(LIST_TOOLS))
				.isEqualTo(McpTransportResponse.result(new ListToolsResult(List.of("echo", "add"))));
	}

	@Test
	void callToolAnswersWithTheResultOfTheNamedTool() {
		McpServer server = serverWith(McpTool.of("echo", request -> McpResponse.result(
				new CallToolResult(request.name() + ": " + request.arguments().get("text")))));

		assertThat(server.handle(callTool("echo")))
				.isEqualTo(McpTransportResponse.result(new CallToolResult("echo: hello")));
	}

	@Test
	void unknownToolIsAnsweredWithInvalidParams() {
		McpServer server = serverWith();

		assertThat(server.handle(callTool("nope")))
				.isEqualTo(McpTransportResponse.error(new McpError(McpError.INVALID_PARAMS, "Unknown tool: nope")));
	}

	@Test
	void paramsOfAnotherMethodAreAnsweredWithInvalidParams() {
		McpServer server = serverWith();
		McpRequest request = new McpRequest(McpMethods.TOOLS_CALL, new ListToolsRequest());

		assertThat(server.handle(request))
				.isEqualTo(McpTransportResponse.error(new McpError(McpError.INVALID_PARAMS, "Invalid params for tools/call")));
	}

	@Test
	void toolFailureIsAnsweredWithAnInternalError() {
		McpServer server = serverWith(
				McpTool.of("boom", request -> {
					throw new IllegalStateException("handler failed");
				}),
				McpTool.of("ok", request -> McpResponse.result(new CallToolResult("ok"))));

		assertThat(server.handle(callTool("boom")))
				.isEqualTo(McpTransportResponse.error(new McpError(McpError.INTERNAL_ERROR, "handler failed")));

		// each request is answered on its own, so a failed one doesn't affect the next
		assertThat(server.handle(callTool("ok"))).isEqualTo(McpTransportResponse.result(new CallToolResult("ok")));
	}

	@Test
	void toolAnswersWithTheErrorItThrows() {
		McpServer server = serverWith(McpTool.of("strict", request -> {
			throw new McpException(McpError.INVALID_PARAMS, "Missing argument: count");
		}));

		assertThat(server.handle(callTool("strict")))
				.isEqualTo(McpTransportResponse.error(new McpError(McpError.INVALID_PARAMS, "Missing argument: count")));
	}

	@Test
	void toolRegisteredTwiceIsRejected() {
		McpTool echo = McpTool.of("echo", request -> McpResponse.result(new CallToolResult("")));

		assertThatIllegalArgumentException().isThrownBy(() -> ToolsFeature.of(echo, echo));
	}

	// -- tools: request/stream ------------------------------------------------

	@Test
	void streamingToolSendsProgressThenTheResult() throws Exception {
		McpServer server = serverWith(McpTool.of("slow", request -> McpResponse.streaming(notifier -> {
			notifier.notify(new ProgressNotification(1, 2.0, null));
			notifier.notify(new ProgressNotification(2, 2.0, null));
			return new CallToolResult("done");
		})));

		McpTransportResponse.Streaming response = (McpTransportResponse.Streaming) server.handle(callTool("slow"));
		assertThat(drain(response.messages())).containsExactly(
				new ProgressNotification(1, 2.0, null),
				new ProgressNotification(2, 2.0, null),
				new CallToolResult("done"));
	}

	@Test
	void streamingFailureEndsTheStreamWithAnError() throws Exception {
		McpServer server = serverWith(McpTool.of("slow", request -> McpResponse.streaming(notifier -> {
			notifier.notify(new ProgressNotification(1));
			throw new IOException("backend unavailable");
		})));

		McpTransportResponse.Streaming response = (McpTransportResponse.Streaming) server.handle(callTool("slow"));
		assertThat(drain(response.messages())).containsExactly(
				new ProgressNotification(1),
				new McpError(McpError.INTERNAL_ERROR, "backend unavailable"));
	}

	@Test
	void closingTheStreamCancelsTheTool() throws Exception {
		AtomicBoolean interrupted = new AtomicBoolean();
		McpServer server = serverWith(McpTool.of("hang", request -> McpResponse.streaming(notifier -> {
			notifier.notify(new ProgressNotification(0));
			try {
				Thread.sleep(Long.MAX_VALUE);
			}
			catch (InterruptedException ex) {
				interrupted.set(true);
				throw ex;
			}
			return new CallToolResult("never");
		})));

		try (Source<McpMessage> messages = ((McpTransportResponse.Streaming) server.handle(callTool("hang"))).messages()) {
			assertThat(messages.receiveNext()).isTrue();
			assertThat(messages.next()).isEqualTo(new ProgressNotification(0));
		}

		// close() waits for the body to stop
		assertThat(interrupted).isTrue();
	}

	@Test
	void toolDecidesPerCallWhetherToStream() throws Exception {
		McpServer server = serverWith(McpTool.of("maybe", request -> request.arguments().containsKey("slow") ?
				McpResponse.streaming(notifier -> {
					notifier.notify(new ProgressNotification(1));
					return new CallToolResult("slow result");
				}) :
				McpResponse.result(new CallToolResult("fast result"))));

		assertThat(server.handle(callTool("maybe")))
				.isEqualTo(McpTransportResponse.result(new CallToolResult("fast result")));
		McpRequest slow = new McpRequest(McpMethods.TOOLS_CALL, new CallToolRequest("maybe", Map.of("slow", true)));
		McpTransportResponse.Streaming response = (McpTransportResponse.Streaming) server.handle(slow);
		assertThat(drain(response.messages())).containsExactly(
				new ProgressNotification(1), new CallToolResult("slow result"));
	}

	// -- subscriptions/listen -------------------------------------------------

	@Test
	void eachListenStreamReceivesChangesUntilItCloses() throws Exception {
		McpChangeFeed changes = TestThreads.changeFeed();
		McpServer server = TestThreads.serverBuilder().subscriptions(changes).build();

		Source<McpMessage> a = ((McpTransportResponse.Streaming) server.handle(LISTEN)).messages();
		Source<McpMessage> b = ((McpTransportResponse.Streaming) server.handle(LISTEN)).messages();
		awaitListeners(changes, 2);

		changes.broadcast(new ToolsListChangedNotification());
		assertThat(a.receiveNext()).isTrue();
		assertThat(a.next()).isEqualTo(new ToolsListChangedNotification());
		assertThat(b.receiveNext()).isTrue();
		assertThat(b.next()).isEqualTo(new ToolsListChangedNotification());

		a.close();

		try (b) {
			changes.broadcast(new ToolsListChangedNotification());
			assertThat(b.receiveNext()).isTrue();
			assertThat(b.next()).isEqualTo(new ToolsListChangedNotification());
		}
	}

	@Test
	void closeGracefullyEndsListenStreamsWithAResult() throws Exception {
		McpChangeFeed changes = TestThreads.changeFeed();
		McpServer server = TestThreads.serverBuilder().subscriptions(changes).build();

		Source<McpMessage> listen = ((McpTransportResponse.Streaming) server.handle(LISTEN)).messages();
		awaitListeners(changes, 1);
		changes.broadcast(new ToolsListChangedNotification());
		server.closeGracefully();

		assertThat(drain(listen)).containsExactly(new ToolsListChangedNotification(), new ListenResult());
	}

	@Test
	void broadcastWithoutListenersReturnsAndLaterListenersReceiveNewChanges() throws Exception {
		McpChangeFeed changes = TestThreads.changeFeed();
		McpServer server = TestThreads.serverBuilder().subscriptions(changes).build();

		// Well past the capacity of the feed's queue, so a queue that kept them would block.
		for (int i = 0; i < 10_000; i++) {
			changes.broadcast(new ProgressNotification(i));
		}

		try (Source<McpMessage> listen = ((McpTransportResponse.Streaming) server.handle(LISTEN)).messages()) {
			awaitListeners(changes, 1);
			changes.broadcast(new ToolsListChangedNotification());
			// Changes still queued when the stream opened may reach it first.
			McpMessage message;
			do {
				assertThat(listen.receiveNext()).isTrue();
				message = listen.next();
			}
			while (message instanceof ProgressNotification);
			assertThat(message).isEqualTo(new ToolsListChangedNotification());
		}
	}

	// Listen streams register with the feed asynchronously, once their body starts.
	private static void awaitListeners(McpChangeFeed changes, int count) throws InterruptedException {
		while (changes.listenerCount() != count) {
			Thread.sleep(1);
		}
	}

	// -- custom features ------------------------------------------------------

	@Test
	void unknownMethodIsAnsweredWithMethodNotFound() {
		McpServer server = TestThreads.serverBuilder().build();

		assertThat(server.handle(LIST_TOOLS))
				.isEqualTo(McpTransportResponse.error(new McpError(McpError.METHOD_NOT_FOUND, "Method not found: tools/list")));
	}

	@Test
	void methodHandledByTwoFeaturesIsRejected() {
		McpFeature custom = new McpFeature() {

			@Override
			public Set<String> methods() {
				return Set.of(McpMethods.TOOLS_LIST);
			}

			@Override
			public McpResponse<?> handle(McpRequest request) {
				return McpResponse.result(new ListToolsResult(List.of()));
			}

		};
		McpServer.Builder builder = TestThreads.serverBuilder().feature(ToolsFeature.of());

		assertThatIllegalArgumentException().isThrownBy(() -> builder.feature(custom));
	}

}
