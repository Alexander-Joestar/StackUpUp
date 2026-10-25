package io.alexjoest.stackupup.rules.io

import io.alexjoest.stackupup.StackUpUpIds
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class RuleSourceLocatorTest {
    @AfterEach
    fun tearDown() {
        RuleFileLocator.resetForTests()
        RuleSourceLocator.setWorldDirectoryForTests(null)
    }

    @Test
    fun shouldReturnGlobalWorldUserInOrder() {
        val tempDir = createTempDirectory("stackupup-source-locator").toFile()
        val configDir = File(tempDir, "config").apply { mkdirs() }
        val rulesDir = File(configDir, StackUpUpIds.MOD_ID).apply { mkdirs() }
        File(rulesDir, "a-pack.su").writeText("", Charsets.UTF_8)
        File(rulesDir, "z-pack.su").writeText("", Charsets.UTF_8)
        File(rulesDir, StackUpUpIds.USER_RULES_FILE_NAME).writeText("", Charsets.UTF_8)

        val worldDir = File(tempDir, "saves/demo/data/${StackUpUpIds.MOD_ID}").apply { mkdirs() }
        File(worldDir, StackUpUpIds.WORLD_MARKDOWN_RULES_FILE_NAME).writeText("", Charsets.UTF_8)

        RuleFileLocator.setConfigDirectory(configDir)
        RuleSourceLocator.setWorldDirectoryForTests(File(tempDir, "saves/demo"))

        assertEquals(
            listOf(
                File(worldDir, StackUpUpIds.WORLD_MARKDOWN_RULES_FILE_NAME).absolutePath,
                File(rulesDir, "a-pack.su").absolutePath,
                File(rulesDir, "z-pack.su").absolutePath,
                File(rulesDir, "user.su").absolutePath,
            ),
            RuleSourceLocator.resolveLoadOrder().map(File::getAbsolutePath),
        )
    }

    /**
     * 每次启动实际会写**两个**规则文件：空的 `main.su`（`RuleFileTemplate.ensureExists`，
     * `RuleFileTemplate.kt:12` 写入空串）和非空的 `example.su`
     * （`RuleFileExampleTemplate.refreshExample`，由 `postInit` 的
     * `RuleRuntimeCoordinator.syncExampleFiles` 触发，`StackUpUp.kt:102`）。
     *
     * 所以「出箱加载 0 条规则」不是「目录里没有规则文件」，而是**靠按名排除**：
     * `RuleSourceLocator.kt:79` 把 `example.su` 排除出加载集，`:77`/`:89` 同时排除
     * `example.su.md`。本用例守护这条排除链——它是「空规则集下本 mixin 出箱即有效」
     * 整段论证的前提，排除逻辑一旦被改动，那个论证就会静默失效。
     */
    @Test
    fun emptyLoadSetWhenOnlyEmptyMainAndNonEmptyExamplesExist() {
        val tempDir = createTempDirectory("stackupup-source-locator-example").toFile()
        val configDir = File(tempDir, "config").apply { mkdirs() }
        val rulesDir = File(configDir, StackUpUpIds.MOD_ID).apply { mkdirs() }

        // 出箱形态：main.su 为空，example.su / example.su.md 非空（模板内容带真实规则行）。
        File(rulesDir, StackUpUpIds.RULES_FILE_NAME).writeText("", Charsets.UTF_8)
        File(rulesDir, StackUpUpIds.EXAMPLE_RULES_FILE_NAME).writeText(
            "item in [minecraft:egg, minecraft:snowball] -> 128\n".repeat(8),
            Charsets.UTF_8,
        )
        File(rulesDir, StackUpUpIds.EXAMPLE_MARKDOWN_RULES_FILE_NAME).writeText(
            "# not loaded\nitem in [minecraft:egg] -> 128\n",
            Charsets.UTF_8,
        )

        RuleFileLocator.setConfigDirectory(configDir)
        // 显式给一个不存在的工作目录，避免 currentWorldDirectory() 在无 FML 环境的单测里抛 NPE。
        RuleSourceLocator.setWorldDirectoryForTests(File(tempDir, "no-such-world"))

        // 非空示例确实在磁盘上，排除不是「文件不存在」的副作用。
        assertTrue(
            File(rulesDir, StackUpUpIds.EXAMPLE_RULES_FILE_NAME).length() > 0,
            "example.su 必须非空，否则本用例退化成「文件不存在」而失去意义",
        )
        assertTrue(
            File(rulesDir, StackUpUpIds.EXAMPLE_MARKDOWN_RULES_FILE_NAME).length() > 0,
            "example.su.md 必须非空，否则无法证明 :89 的同名排除生效",
        )

        // 加载顺序里只剩 main.su（空文件，解析出 0 条规则）；两个非空 example 文件都不在加载集中。
        assertEquals(
            listOf(File(rulesDir, StackUpUpIds.RULES_FILE_NAME).absolutePath),
            RuleSourceLocator.resolveLoadOrder().map(File::getAbsolutePath),
            "非空 example.su / example.su.md 必须被按名排除，加载集只剩空的 main.su（0 条规则）",
        )

        // 另一条承重事实：真实模板确实含有能解析的规则（否则「非空 example.su 被排除」就失去意义）。
        // 注意不能对整份模板跑一次 load：模板里含散文/语法说明行（如开头的 "EDITING THIS FILE WILL
        // HAVE NO EFFECT."），整批 load 会因 unsupported_field 整体失败、返回 0 条规则。真实语义是「模板里存在
        // 可解析规则行」，故逐行解析后计数。只断言 > 0，不写死条数——模板会随版本增删示例。
        val parseableTemplateLines = RuleFileExampleTemplate.exampleContent.lines()
            .filter { it.contains("->") }
            .count { line ->
                val result = DslRuleSource.fromLines(listOf(line))
                result.errors.isEmpty() && result.snapshot.rules.isNotEmpty()
            }
        assertTrue(
            parseableTemplateLines > 0,
            "exampleContent 模板必须至少有一行能解析成规则，否则「非空示例被按名排除」不构成有意义的风险",
        )
    }
}
