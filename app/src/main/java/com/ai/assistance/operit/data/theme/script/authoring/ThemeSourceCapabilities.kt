@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.ai.assistance.operit.data.theme.script.authoring

import kotlinx.serialization.descriptors.*
import com.ai.assistance.operit.data.theme.script.ThemeScriptContext

data class ThemeSourceCapability(val id: String, val detail: String)

/** 从当前安装包的序列化描述符遍历字段，通配位置只表示 map 或 list 的结构。 */
object ThemeSourceCapabilities {
    fun fields(): List<ThemeSourceCapability> = buildList {
        fun visit(descriptor: SerialDescriptor, path: ThemeJsonPath) {
            when (descriptor.kind) {
                StructureKind.CLASS -> (0 until descriptor.elementsCount).forEach { index ->
                    val name = descriptor.getElementName(index)
                    val child = descriptor.getElementDescriptor(index)
                    val next = path + name
                    val rule = ThemeSourceSchema.rule(descriptor, name, next)
                    add(ThemeSourceCapability(next.joinToString("."), listOf(child.kind.toString(), if (next.firstOrNull() == "context") "readonly" else "", if (child.isNullable) "null" else "", rule.description()).filter(String::isNotBlank).joinToString(" · ")))
                    visit(child, next)
                }
                StructureKind.MAP -> visit(descriptor.getElementDescriptor(1), path + "*")
                StructureKind.LIST -> visit(descriptor.getElementDescriptor(0), path + "[]")
                else -> Unit
            }
        }
        visit(ThemeSourceSchema.manifest, listOf("manifest"))
        visit(ThemeScriptContext.serializer().descriptor, listOf("context"))
    }
}