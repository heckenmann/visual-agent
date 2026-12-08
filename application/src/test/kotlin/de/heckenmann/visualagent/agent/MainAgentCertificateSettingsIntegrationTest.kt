package de.heckenmann.visualagent.agent

import de.heckenmann.visualagent.VisualAgentApplication
import de.heckenmann.visualagent.agent.config.AgentToolConfigService
import de.heckenmann.visualagent.agent.provider.ProviderToolCallbacks
import de.heckenmann.visualagent.server.SpringAgentPort
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.boot.WebApplicationType
import org.springframework.boot.builder.SpringApplicationBuilder
import java.nio.file.Path
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MainAgentCertificateSettingsIntegrationTest {
    @TempDir
    lateinit var temporaryDirectory: Path

    @Test
    fun `desktop approval enables real managed certificate callbacks without terminal`() {
        SpringApplicationBuilder(VisualAgentApplication::class.java)
            .web(WebApplicationType.NONE)
            .properties(
                "visual-agent.ui.enabled=false",
                "visual-agent.db.path=$temporaryDirectory/database",
                "spring.main.lazy-initialization=true",
            ).run()
            .use { context ->
                val desktop = context.getBean(SpringAgentPort::class.java)
                val configuration = context.getBean(AgentToolConfigService::class.java)
                val provider = context.getBean(ProviderToolCallbacks::class.java)

                fun callbacks() = provider.functionCallbacks(configuration.mainAgentTools(), mapOf("agent" to "main"))

                fun keyStore() = callbacks().singleOrNull { it.toolDefinition.name() == "security_keystore" }

                fun trustStore() = callbacks().singleOrNull { it.toolDefinition.name() == "security_truststore" }
                val id = "security:keystore"
                val trustId = "security:truststore"

                assertNull(keyStore())
                assertFalse(desktop.mainAgentTools().single { it.definition.id == id }.selected)
                desktop.setMainAgentTool(id, true)
                assertNull(keyStore())
                assertTrue(desktop.mainAgentTools().single { it.definition.id == id }.canApproveCertificateAccess)
                desktop.approveMainCertificateTool(id)

                val tool = assertNotNull(keyStore())
                assertTrue(callbacks().none { it.toolDefinition.name() == "terminal" })
                val generated =
                    tool.call(
                        """{"action":"generateCertificate","alias":"test-ca","subject":"CN=Test CA",
                            "certificateAuthority":true,"validityDays":30}""",
                    )
                assertEquals(
                    "true",
                    Json
                        .parseToJsonElement(generated)
                        .jsonObject
                        .getValue("success")
                        .jsonPrimitive.content,
                )
                assertContains(tool.call("""{"action":"inspect","alias":"test-ca"}"""), "test-ca")

                val exported = Json.parseToJsonElement(tool.call("""{"action":"exportCertificate","alias":"test-ca"}""")).jsonObject
                val pem =
                    exported
                        .getValue("data")
                        .jsonObject
                        .getValue("pem")
                        .jsonPrimitive.content
                assertContains(pem, "BEGIN CERTIFICATE")
                assertFalse(pem.contains("PRIVATE KEY"))
                assertNull(trustStore())
                desktop.setMainAgentTool(trustId, true)
                assertNull(trustStore())
                desktop.approveMainCertificateTool(trustId)
                val trust = assertNotNull(trustStore())
                val request =
                    buildJsonObject {
                        put("action", "importCertificate")
                        put("alias", "imported-test-ca")
                        put("certificate", pem)
                    }
                val imported = Json.parseToJsonElement(trust.call(request.toString())).jsonObject
                assertEquals("true", imported.getValue("success").jsonPrimitive.content)
                assertContains(trust.call("""{"action":"inspect","alias":"imported-test-ca"}"""), "imported-test-ca")
                desktop.setMainAgentTool(trustId, false)
                assertNull(trustStore())

                desktop.setMainAgentTool(id, false)
                assertNull(keyStore())
            }
    }
}
