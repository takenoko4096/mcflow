package io.github.takenoko4096.bcl.server

import io.github.takenoko4096.bcl.brigadier.dispatcher.CommandDispatcher
import org.eclipse.lsp4j.*
import org.eclipse.lsp4j.jsonrpc.messages.Either
import org.eclipse.lsp4j.services.LanguageClient
import org.eclipse.lsp4j.services.LanguageClientAware
import org.eclipse.lsp4j.services.LanguageServer
import org.eclipse.lsp4j.services.TextDocumentService
import org.eclipse.lsp4j.services.WorkspaceService
import java.util.concurrent.CompletableFuture

class BedrockCommandLanguageServer(
    val vanillaCommandDispatcher: CommandDispatcher,
    val commentCommandDispatcher: CommandDispatcher
) : LanguageServer, LanguageClientAware {
    private val textDocumentService = McflowTextDocumentService(this) // BclTextDocumentService(this)

    private val workspaceService = McflowWorkspaceService(this)

    lateinit var client: LanguageClient

    override fun connect(client: LanguageClient) {
        this.client = client
    }

    override fun initialize(initializeParams: InitializeParams): CompletableFuture<InitializeResult> {
        return CompletableFuture.completedFuture(InitializeResult(
            ServerCapabilities().apply {
                textDocumentSync = Either.forLeft(TextDocumentSyncKind.Incremental)

                inlayHintProvider = Either.forLeft(true)

                signatureHelpProvider = SignatureHelpOptions().apply {
                    triggerCharacters = TRIGGER_CHARACTERS
                }

                completionProvider = CompletionOptions().apply {
                    triggerCharacters = TRIGGER_CHARACTERS
                }

                semanticTokensProvider = SemanticTokensWithRegistrationOptions().apply {
                    legend = SemanticTokensLegend(
                        BclSemanticTokenType.entries.map { it.getString() },
                        emptyList()
                    )
                    full = Either.forLeft(true)
                }

                // capabilities.hoverProvider = Either.forLeft(true)
            }
        ))
    }

    override fun shutdown(): CompletableFuture<Any> {
        return CompletableFuture.completedFuture(null)
    }

    override fun exit() {
        kotlin.system.exitProcess(0)
    }

    override fun getTextDocumentService(): TextDocumentService {
        return textDocumentService
    }

    override fun getWorkspaceService(): WorkspaceService {
        return workspaceService
    }

    companion object {
        private val TRIGGER_CHARACTERS = listOf(" ", "\"", ",", "=", ":", "@", "/", "~", "^")
    }
}
