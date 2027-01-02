package io.github.takenoko4096.bcl.brigadier.argument.type

import io.github.takenoko4096.bcl.WithSpan
import io.github.takenoko4096.bcl.brigadier.argument.Argument
import io.github.takenoko4096.bcl.brigadier.argument.ArgumentParseContext
import io.github.takenoko4096.bcl.brigadier.argument.ArgumentParseResult
import io.github.takenoko4096.bcl.brigadier.argument.NoValuedArgument
import io.github.takenoko4096.bcl.brigadier.value.entity.EntitySelector
import io.github.takenoko4096.bcl.brigadier.value.json.value.CommandJsonArray
import io.github.takenoko4096.bcl.brigadier.value.json.value.CommandJsonObject
import io.github.takenoko4096.bcl.brigadier.value.json.schema.CommandJsonSchema
import io.github.takenoko4096.bcl.brigadier.value.json.schema.ObjectSchema
import io.github.takenoko4096.bcl.brigadier.value.json.value.CommandJsonString
import io.github.takenoko4096.bcl.brigadier.value.text.AbstractTextComponent
import io.github.takenoko4096.bcl.brigadier.value.text.RawText
import io.github.takenoko4096.bcl.brigadier.value.text.ScoreComponent
import io.github.takenoko4096.bcl.brigadier.value.text.SelectorComponent
import io.github.takenoko4096.bcl.brigadier.value.text.TextComponent
import io.github.takenoko4096.bcl.brigadier.value.text.TranslateComponent
import io.github.takenoko4096.bcl.tokenizer.SourcePosition
import io.github.takenoko4096.bcl.tokenizer.SourceRange

class RawTextComponentArgumentType : JsonObjectArgumentType<RawText>("rawtext") {
    val rawtext: ObjectSchema
    val root: ObjectSchema

    init {
        rawtext = CommandJsonSchema.Builder.build {
            property("text") {
                optional = true
                duplicatable = true
                append(createString())
            }

            property("translate") {
                optional = true
                duplicatable = true
                append(createString())
            }

            property("with") {
                optional = true
                duplicatable = true
                appendArray(createString())
            }

            property("selector") {
                optional = true
                duplicatable = true
                append(createString()) // TODO
            }

            property("score") {
                optional = true
                duplicatable = true
                appendObject {
                    property("name") {
                        optional = false
                        duplicatable = true
                        append(createString()) // TODO
                    }

                    property("objective") {
                        optional = false
                        duplicatable = true
                        append(createString()) // TODO
                    }
                }
            }
        }

        root = CommandJsonSchema.Builder.build {
            property("rawtext") {
                optional = false
                duplicatable = true

                appendArray(rawtext)
            }
        }

        (rawtext.keys["with"]!!.schemas as MutableSet<CommandJsonSchema>).add(root)
    }

    override fun getSchema() = root

    override fun interpret(context: ArgumentParseContext, obj: CommandJsonObject): RawText {
        val (reader, _, _, diagnostics, _) = context

        if (!root.validate(obj, reader.sourceCode, diagnostics)) {
            return RawText(emptyList(), obj)
        }

        val rawtexts = obj.getWrappers("rawtext", CommandJsonArray::class)
            .map { array ->
                array.list.map { element ->
                    element as CommandJsonObject
                    toComponent(context, element)
                }
            }

        val components = rawtexts.first()

        return RawText(components, obj)
    }

    private fun parseQuotedSelectorString(context: ArgumentParseContext, string: CommandJsonString): ArgumentParseResult<EntitySelector> {
        val sourceRange = string.sourceSpan.toSourceRange(context.reader.sourceCode)

        return EntitySelector.parse(
            context,
            SourceRange(
                SourcePosition.toSourcePosition(context.reader.sourceCode, sourceRange.start.index + 1)!!,
                SourcePosition.toSourcePosition(context.reader.sourceCode, sourceRange.endExclusive.index - 1)!!
            ),
            sourceRange
        )
    }

    private fun toComponent(context: ArgumentParseContext, obj: CommandJsonObject): AbstractTextComponent {
        val (reader, _, _, diagnostics, _) = context

        // To be valid, an object must contain one content tag: [String] text, [String] translate, [NBT Compound / JSON Object] score, or [String] selector. Having more than one is allowed, but only one is used.[note 4]
        var component: AbstractTextComponent = AbstractTextComponent.Empty(obj)

        if ("score" in obj) {
            val scores = obj.getWrappers("score", CommandJsonObject::class)

            val scoreComponents = scores.mapNotNull {
                val names = it.getStrings("name")
                val objectives = it.getStrings("objective")

                val selectors = names.mapNotNull { name ->
                    val result = parseQuotedSelectorString(context, name)
                    if (result is Argument) {
                        name to result.value
                    }
                    else null
                }

                val objective = objectives.firstOrNull()
                val pair = selectors.firstOrNull()

                if (pair == null || objective == null) null
                else {
                    ScoreComponent(
                        WithSpan(pair.second, pair.first.sourceSpan),
                        WithSpan(objective.value, objective.sourceSpan),
                        it
                    )
                }
            }

            scoreComponents.firstOrNull()?.run {
                component = this
            }
        }

        if ("selector" in obj) {
            val selectors = obj.getStrings("selector")

            val selectorComponents = selectors.mapNotNull { string ->
                val v = when (val result = parseQuotedSelectorString(context, string)) {
                    is Argument<EntitySelector> -> {
                        SelectorComponent(
                            WithSpan(result.value, string.sourceSpan),
                            obj
                        )
                    }
                    is NoValuedArgument<EntitySelector> -> {
                        null
                    }
                }

                v
            }

            selectorComponents.firstOrNull()?.run {
                component = this
            }
        }

        if ("text" in obj) {
            val texts = obj.getStrings("text")
            val text = texts.first()

            return TextComponent(
                WithSpan(text.value, text.sourceSpan),
                obj
            )
        }

        val translate = if ("translate" in obj) {
            obj.getStrings("translate").first()
        }
        else null

        val with = if ("with" in obj) {
            val withs = obj.getAny("with")

            withs.filterIsInstance<CommandJsonArray>().forEach {
                for (element in it.list) {
                    if (element.value !is String) {
                        diagnostics.add(reader.diagnostic(element.sourceSpan, "rawtext の解釈に失敗しました: 配列を保持する with の要素は文字列である必要があります"))
                    }
                }
            }

            val withRawTexts = withs.filterIsInstance<CommandJsonObject>().map {
                interpret(context, it)
            }

            when (val with = withs.first()) {
                is CommandJsonArray -> {
                    val strings = with.list.map { WithSpan(it.value as String, it.sourceSpan) }
                    TranslateComponent.Strings(strings, with)
                }
                is CommandJsonObject -> {
                    withRawTexts.first()
                }
                else -> null
            }
        }
        else null

        if (translate != null || with != null) {
            return TranslateComponent(
                if (translate == null) null else WithSpan(translate.value, translate.sourceSpan),
                with,
                obj
            )
        }

        return component
    }
}
