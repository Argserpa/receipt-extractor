package dev.robert.receipts.tools

import org.springframework.ai.chat.client.ChatClientRequest
import org.springframework.ai.chat.client.ChatClientResponse
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor
import org.springframework.ai.chat.client.advisor.api.CallAdvisor
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain

/**
 * Counts the calls to the model in one request. Ordered after Spring AI's ToolCallingAdvisor, so it sits
 * inside the tool loop and sees every round: the first call plus one per batch of tool results.
 * One instance per request, like ReceiptTools.
 */
class ModelCallCounter : CallAdvisor {

    var calls = 0
        private set

    override fun adviseCall(request: ChatClientRequest, chain: CallAdvisorChain): ChatClientResponse {
        calls++
        return chain.nextCall(request)
    }

    override fun getName() = "ModelCallCounter"

    override fun getOrder() = ToolCallingAdvisor.DEFAULT_ORDER + 1
}
