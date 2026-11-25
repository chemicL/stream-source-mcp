# stream-source-mcp

## Overview

The [Model Context Protocol](https://modelcontextprotocol.io) (MCP) lets an application expose tools and data to AI models.
A client sends requests to a server, and the server answers with a result, or with a stream of notifications followed by a result.

The [MCP Java SDK](https://github.com/modelcontextprotocol/java-sdk) offers every type in two variants, a reactive one built on Project Reactor and a synchronous one layered on top.
Users choose between them, and Reactor is a dependency even for code that only uses the synchronous API.

[Virtual threads](https://openjdk.org/jeps/444) made blocking cheap.
Code can block to wait for a network response without tying up an operating system thread.
What remains is a way to stream data in imperative style, with backpressure and cancellation.

[stream-source](https://github.com/spring-projects-experimental/stream-source) is a small library for exactly that.
A consumer receives items in a simple loop, and a producer may run on its own thread.
It has a Java 17 baseline, runs on virtual threads on Java 21+, and its blocking style fits [Structured Concurrency](https://openjdk.org/jeps/543) as that arrives in the JDK.

This project explores what a high-level MCP API looks like when built that way.
It is a minimal, test-only proof of concept of a simpler API for the MCP Java SDK: one variant of each type, imperative and blocking in both the API and the implementation, with no dependency on Reactor.

It follows the shape of the SDK's stateless API for the 2026-07-28 revision of MCP, and implements just enough of the protocol to show the patterns: tools and `subscriptions/listen`.
Like *stream-source*, it works on Java 17 and makes use of virtual threads on Java 21+.

What it shows:

- There is one variant of each type, and it blocks.
- A call returns its result, and a failure is an exception.
- Streams are a `Source` read in a loop, with no reactive types in the API.
- Backpressure comes from blocking: a producer waits while its consumer falls behind.
- Cancellation comes from closing a `Source` or interrupting a thread.

For more details, see [DESIGN.md](DESIGN.md) and [FAQ.md](FAQ.md).


## Example

A server with two tools, one that answers right away and one that reports progress before it answers:

```java
McpChangeFeed changes = new McpChangeFeed();

McpServer server = McpServer.builder()
	.feature(ToolsFeature.of(
		McpTool.of("echo", request -> McpResponse.result(new CallToolResult("echo"))),
		McpTool.of("slow", request -> McpResponse.streaming(notifier -> {
			notifier.notify(new ProgressNotification(1, 2.0, "halfway"));
			return new CallToolResult("done");
		}))))
	.subscriptions(changes)
	.build();

// Later, when the tools change, tell every listening client
changes.broadcast(new ToolsListChangedNotification());
```

A client that lists the tools, calls one, and listens for changes:

```java
McpClient client = McpClient.builder(transport).build();

ListToolsResult tools = client.tools().list();

CallToolResult result = client.tool("slow")
	.arguments(Map.of("text", "hi"))
	.notifications(notification -> show(notification))
	.call();

try (Source<Notification> changes = client.listen().open()) {
	while (changes.receiveNext()) {
		Notification change = changes.next();
		// refresh the list of tools
	}
}
```

Each call blocks the calling thread until the server answers.
On a virtual thread, that is cheap.


## Scope

This project is a sketch of an API, not a usable MCP implementation.

- The protocol is cut down to `tools/list`, `tools/call` and `subscriptions/listen`.
- The requests, results and notifications in `mcp.schema` have only a few fields each.
- There is no network transport and no JSON. Objects are passed as they are.
- Multi round-trip requests (`InputRequiredResult`), `_meta`, and listen filters are not modelled.

The client is tested against scripted transports that stand in for the network.
The server is tested by calling it directly, the way a transport would.


## Requirements and Use

The project has a Java 17 baseline.

On Java 21+, the server runs streaming bodies, and the change feed delivers changes, on virtual threads by default.
On Java 17, which has no virtual threads, pass in an `ExecutorService` instead:

```java
ExecutorService executor = Executors.newCachedThreadPool();

McpChangeFeed changes = new McpChangeFeed(executor);

McpServer server = McpServer.builder()
	.executor(executor)
	.subscriptions(changes)
	.build();
```

Without one, `new McpChangeFeed()` and the first streaming answer of the server throw `IllegalStateException` on Java 17, as *stream-source* does.
The client needs no executor: it reads each answer on the calling thread.

The build uses a Java 25 toolchain, compiles for Java 17, and runs the tests on both Java 25 and Java 17.
It depends on stream-source 0.8.0 and [JSpecify](https://jspecify.dev/).

```
./gradlew build
```
