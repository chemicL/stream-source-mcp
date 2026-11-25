/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.server;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import mcp.McpException;
import mcp.McpRequest;
import mcp.schema.CallToolRequest;
import mcp.schema.ListToolsRequest;
import mcp.schema.ListToolsResult;
import mcp.schema.McpError;
import mcp.schema.McpMethods;
import mcp.schema.Request;

/**
 * Serves {@code tools/list} and {@code tools/call} for a fixed set of tools.
 */
public final class ToolsFeature implements McpFeature {

	private final Map<String, McpTool> tools;

	private ToolsFeature(Map<String, McpTool> tools) {
		this.tools = tools;
	}

	/**
	 * Create a feature for the given tools, listed in that order.
	 * @throws IllegalArgumentException if two tools have the same name
	 */
	public static ToolsFeature of(McpTool... tools) {
		Map<String, McpTool> byName = new LinkedHashMap<>();
		for (McpTool tool : tools) {
			if (byName.putIfAbsent(tool.name(), tool) != null) {
				throw new IllegalArgumentException("Tool " + tool.name() + " is registered more than once");
			}
		}
		return new ToolsFeature(byName);
	}

	@Override
	public Set<String> methods() {
		return Set.of(McpMethods.TOOLS_LIST, McpMethods.TOOLS_CALL);
	}

	@Override
	public McpResponse<?> handle(McpRequest request) throws Exception {
		Request params = request.params();
		if (params instanceof ListToolsRequest && request.method().equals(McpMethods.TOOLS_LIST)) {
			return McpResponse.result(new ListToolsResult(List.copyOf(this.tools.keySet())));
		}
		if (params instanceof CallToolRequest call && request.method().equals(McpMethods.TOOLS_CALL)) {
			McpTool tool = this.tools.get(call.name());
			if (tool == null) {
				throw new McpException(McpError.INVALID_PARAMS, "Unknown tool: " + call.name());
			}
			return tool.handler().call(call);
		}
		throw new McpException(McpError.INVALID_PARAMS, "Invalid params for " + request.method());
	}

}
