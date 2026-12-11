package com.hghubx.studio

import com.hghubx.studio.controller.StudioController
import com.hghubx.studio.controller.StudioPlatform
import com.hghubx.studio.core.AiBuildOptions
import com.hghubx.studio.core.AiBuilder
import com.hghubx.studio.core.BuildOptions
import com.hghubx.studio.core.Channel
import com.hghubx.studio.core.Healer
import com.hghubx.studio.core.HghubxCrypto
import com.hghubx.studio.core.KeyStore
import com.hghubx.studio.core.PackageSpec
import com.hghubx.studio.core.Shortcut
import com.hghubx.studio.core.SiteBuilder
import com.hghubx.studio.model.AiProvider
import com.hghubx.studio.model.I18n
import com.hghubx.studio.model.Lang
import com.hghubx.studio.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CoreUnitTest {
    @Test
    fun ed25519BuildVerifyAndShareRoundTrip() {
        val ks = KeyStore.fromSeed(ByteArray(32) { 7 })
        val pkg = HghubxCrypto.buildSignedPackageJson(
            PackageSpec(
                id = "site.example.com",
                name = "测试源 (example.com)",
                origins = listOf("https://example.com"),
                channels = listOf(Channel("1", "电影")),
                shortcuts = listOf(Shortcut("1", "电影", "film")),
                code = "module.exports = { home: function(){ return { items: [] }; } };",
            ),
            ks
        )
        val vr = HghubxCrypto.verifyPackageJson(pkg)
        assertTrue(vr.validSchema)
        assertTrue(vr.hasSignature)
        assertTrue(vr.signatureOk)

        val share = HghubxCrypto.encodePrefixedShare("hghubx-src://", pkg)
        assertTrue(share.startsWith("hghubx-src://"))
        val decoded = HghubxCrypto.decodeShareOrJson(share)
        assertEquals(pkg, decoded)

        val bundle = "{\"bundleVersion\":1,\"sources\":[$pkg,$pkg]}"
        val brep = HghubxCrypto.verifyAnyJsonLang(bundle, Lang.ZH_TW)
        assertTrue(brep.isBundle)
        assertEquals(2, brep.total)
        assertEquals(2, brep.sigValid)
        assertEquals(0, brep.sigInvalid)
    }

    @Test
    fun domainWildcardValidationWorks() {
        assertTrue(HghubxCrypto.isValidWildcardDomain("dyttzyapi.com"))
        assertTrue(HghubxCrypto.isValidWildcardDomain("mm-cg.com"))
        assertFalse(HghubxCrypto.isValidWildcardDomain("1.2.3.4"))
        assertFalse(HghubxCrypto.isValidWildcardDomain("localhost"))
        assertFalse(HghubxCrypto.isValidWildcardDomain("foo.local"))
    }

    @Test
    fun aiReplyFenceAndPromptWork() {
        val fenced = "```javascript\nmodule.exports = { home: function() {} };\n```"
        assertEquals("module.exports = { home: function() {} };", AiBuilder.extractCodeOrJsonFromAiReply(fenced))

        val prompt = AiBuilder.buildOfficialAiPrompt("https://example.com", Lang.ZH_CN)
        assertTrue(prompt.contains("https://example.com"))
        assertTrue(prompt.contains("docs/source-plugins/checklist.md"))

        val cfg = AiBuilder.resolveCustomAiConfig(
            AiBuildOptions(
                url = "https://example.com",
                provider = AiProvider.CUSTOM,
                apiKey = "https://api.deepseek.com/v1/chat/completions|deepseek-chat|sk-test",
            )
        )
        assertEquals("https://api.deepseek.com/v1/chat/completions", cfg.endpoint)
        assertEquals("deepseek-chat", cfg.model)
        assertEquals("sk-test", cfg.bearer)
    }

    @Test
    fun htmlNavAndSanitizeIdWork() {
        assertEquals("site.test.example-com", SiteBuilder.sanitizeSourceId("site", "Test..Example--Com/"))
        val html = """
            <nav>
              <a href="https://18av.mm-cg.com/zh/chinese_list/all/">中文字幕</a>
              <a href="/zh/uncensored/all/">无码精选</a>
              <a href="https://18av.mm-cg.com/login">登录</a>
            </nav>
            <img data-src="https://img.cdn-demo.com/poster/1.jpg" />
        """.trimIndent()
        val (ch, imgs) = SiteBuilder.extractHtmlNavAndImages(html, "https://18av.mm-cg.com")
        assertEquals(2, ch.size)
        assertEquals("/zh/chinese_list/all/", ch[0].id)
        assertEquals(2, imgs.size)
        assertTrue(Healer.isIntentionalSibling("com.settingapp.pornhub-vr"))
        assertEquals("HGhubX Studio v2.0.1", I18n.get(Lang.EN).appTitle)
    }

    @Test
    fun youTubePluginHasGooglevideoMediaOriginsAndPlayer() {
        val ks = KeyStore.fromSeed(ByteArray(32) { 9 })
        assertTrue(SiteBuilder.isYouTubeHost("youtube.com"))
        assertTrue(SiteBuilder.isYouTubeHost("m.youtube.com"))
        assertTrue(SiteBuilder.isYouTubeHost("youtu.be"))
        assertFalse(SiteBuilder.isYouTubeHost("dailymotion.com"))

        val res = SiteBuilder.buildYouTubePlugin(BuildOptions(url = "https://www.youtube.com"), ks)
        val vr = HghubxCrypto.verifyPackageJson(res.packageJson)
        assertTrue(vr.validSchema)
        assertTrue(vr.signatureOk)
        assertTrue(res.packageJson.contains("https://*.googlevideo.com"))
        assertTrue(res.packageJson.contains("/youtubei/v1/"))
        assertTrue(res.packageJson.contains("hlsManifestUrl"))
    }

    @Test
    fun sharedControllerPersistsPrefsAndCopiesPromptOnDesktopPlatform() {
        val tmpDir = Files.createTempDirectory("hghubx-studio-test").toFile()
        try {
            val savedPrefs = mutableMapOf<String, String>()
            var lastClipboard: String? = null
            val fakeDesktop = object : StudioPlatform {
                override val platformName = "Windows"
                override val isDesktop = true
                override val filesRoot: File = tmpDir
                override fun loadPrefs(): Map<String, String> = savedPrefs.toMap()
                override fun savePrefs(values: Map<String, String>) {
                    savedPrefs.clear()
                    savedPrefs.putAll(values)
                }
                override fun copyToClipboard(label: String, text: String) {
                    lastClipboard = text
                }
                override fun openOrShareFile(file: File, chooserTitle: String): String = file.absolutePath
            }

            val controller = StudioController(fakeDesktop)
            try {
                assertTrue(controller.uiState.value.logs.contains("Windows Studio"))
                controller.setLang(Lang.ZH_TW)
                assertEquals("zh_tw", savedPrefs["lang"])
                controller.toggleTheme()
                assertEquals(ThemeMode.LIGHT, controller.uiState.value.theme)
                assertEquals("light", savedPrefs["theme"])

                controller.updateSiteUrl("https://example.org")
                controller.copyAiPrompt()
                assertTrue(lastClipboard?.contains("https://example.org") == true)
            } finally {
                controller.close()
            }
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
