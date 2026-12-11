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
import com.hghubx.studio.platform.PlatformCrypto
import com.hghubx.studio.platform.PlatformFile
import com.hghubx.studio.platform.PlatformZip
import com.hghubx.studio.platform.PureEd25519
import com.hghubx.studio.platform.createTempDirectory
import com.hghubx.studio.platform.toHexLower
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoreUnitTest {
    private fun hexToBytes(hex: String): ByteArray =
        ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }

    @Test
    fun pureEd25519MatchesRfc8032VectorsAndPlatformCrypto() {
        // RFC 8032 Section 7.1 Test Vector 1 (empty message)
        val seed1 = hexToBytes("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60")
        val expectedPk1 = "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a"
        val expectedSig1 =
            "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e06522490155" +
                "5fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b"

        val pk1 = PureEd25519.publicKeyFromSeed(seed1)
        assertEquals(expectedPk1, pk1.toHexLower())
        assertEquals(expectedPk1, PlatformCrypto.ed25519PublicKeyFromSeed(seed1).toHexLower())

        val sig1 = PureEd25519.sign(seed1, ByteArray(0))
        assertEquals(expectedSig1, sig1.toHexLower())
        assertEquals(expectedSig1, PlatformCrypto.ed25519Sign(seed1, ByteArray(0)).toHexLower())
        assertTrue(PureEd25519.verify(pk1, ByteArray(0), sig1))
        assertTrue(PlatformCrypto.ed25519Verify(pk1, ByteArray(0), sig1))
        assertFalse(PureEd25519.verify(pk1, byteArrayOf(1), sig1))

        // RFC 8032 Section 7.1 Test Vector 2 (1-byte message 0x72)
        val seed2 = hexToBytes("4ccd089b28ff96da9db6c346ec114e0f5b8a319f35aba624da8cf6ed4fb8a6fb")
        val expectedPk2 = "3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c"
        val expectedSig2 =
            "92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da" +
                "085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00"
        val msg2 = byteArrayOf(0x72)
        val pk2 = PureEd25519.publicKeyFromSeed(seed2)
        assertEquals(expectedPk2, pk2.toHexLower())
        val sig2 = PureEd25519.sign(seed2, msg2)
        assertEquals(expectedSig2, sig2.toHexLower())
        assertTrue(PureEd25519.verify(pk2, msg2, sig2))
        assertTrue(PlatformCrypto.ed25519Verify(pk2, msg2, sig2))
    }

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
    fun sharedControllerAndZipWorkAcrossAllPlatforms() {
        val tmpDir = createTempDirectory("hghubx-kmp-test")
        try {
            val zipOut = PlatformFile(tmpDir, "test-pack.zip")
            PlatformZip.writeZip(
                zipOut,
                listOf(
                    "hello.txt" to "Hello HGhubX KMP!".encodeToByteArray(),
                    "empty.txt" to ByteArray(0),
                )
            )
            assertTrue(zipOut.exists())
            val zipBytes = zipOut.readBytes()
            // PK\x03\x04 local file header magic
            assertTrue(zipBytes.size > 40)
            assertEquals(0x50.toByte(), zipBytes[0])
            assertEquals(0x4B.toByte(), zipBytes[1])
            assertEquals(0x03.toByte(), zipBytes[2])
            assertEquals(0x04.toByte(), zipBytes[3])

            val savedPrefs = mutableMapOf<String, String>()
            var lastClipboard: String? = null
            val fakePlatform = object : StudioPlatform {
                override val platformName = "macOS"
                override val isDesktop = true
                override val filesRoot: PlatformFile = tmpDir
                override fun loadPrefs(): Map<String, String> = savedPrefs.toMap()
                override fun savePrefs(values: Map<String, String>) {
                    savedPrefs.clear()
                    savedPrefs.putAll(values)
                }
                override fun copyToClipboard(label: String, text: String) {
                    lastClipboard = text
                }
                override fun openOrShareFile(file: PlatformFile, chooserTitle: String): String = file.absolutePath
            }

            val controller = StudioController(fakePlatform)
            try {
                assertTrue(controller.uiState.value.logs.contains("macOS Studio"))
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
