/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.quality

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtNamedDeclaration
import org.jetbrains.kotlin.psi.KtProperty

/** Requires class-level KDoc and individual descriptions for data-class properties. */
internal class DataClassPropertyKDoc(
    config: Config,
) : Rule(config, "Document each data class and directly declared property with KDoc.") {
    override fun visitClass(klass: KtClass) {
        super.visitClass(klass)
        if (!klass.isData()) return

        val classDescription = klass.docComment?.getDefaultSection()?.getContent()
        if (classDescription.isNullOrBlank()) {
            klass.name?.let { name ->
                report(Finding(Entity.atName(klass), "Data class '$name' needs a non-blank class-level KDoc description."))
            }
        }

        val documentedConstructorProperties =
            klass.docComment
                ?.getAllSections()
                .orEmpty()
                .flatMap { it.findTagsByName("property") }
                .filter { it.getContent().isNotBlank() }
                .mapNotNull { it.getSubjectName()?.removeSurrounding("`") }
                .toSet()

        klass.primaryConstructorParameters
            .filter { it.hasValOrVar() && it.name !in documentedConstructorProperties }
            .forEach(::requireDirectKDoc)

        klass.declarations
            .filterIsInstance<KtProperty>()
            .forEach(::requireDirectKDoc)
    }

    private fun requireDirectKDoc(property: KtNamedDeclaration) {
        val name = property.name ?: return
        val description = property.docComment?.getDefaultSection()?.getContent()
        if (description.isNullOrBlank()) {
            report(Finding(Entity.atName(property), "Data class property '$name' needs its own non-blank KDoc."))
        }
    }
}
