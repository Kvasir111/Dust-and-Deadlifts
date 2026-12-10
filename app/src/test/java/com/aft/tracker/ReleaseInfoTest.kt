package com.aft.tracker

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ReleaseInfoTest {
    private fun release(tag: String = "v0.4.1"): JSONObject {
        val name = "Dust-and-Deadlifts-${tag.removePrefix("v")}.apk"
        return JSONObject().put("tag_name",tag).put("draft",false).put("prerelease",false)
            .put("html_url","${ReleaseInfo.REPOSITORY}/releases/tag/$tag")
            .put("assets",JSONArray().put(JSONObject().put("name",name).put("state","uploaded").put("size",1234)
                .put("browser_download_url","${ReleaseInfo.REPOSITORY}/releases/download/$tag/$name")))
    }
    @Test fun `numeric versions compare across minor and major boundaries`() {
        assertTrue(AppVersion.parse("0.10.0")!! > AppVersion.parse("v0.9.9")!!)
        assertTrue(AppVersion.parse("1.0.0")!! > AppVersion.parse("0.99.99")!!)
        assertEquals(AppVersion.parse("v0.4.0"),AppVersion.parse("0.4.0"))
        for (invalid in listOf("", "0.4", "0.4.1-beta", "0.4.1+debug", "00.4.1", "-1.0.0", "9999999999999.0.0", "v0.4.1/../evil")) assertNull(invalid,AppVersion.parse(invalid))
    }
    @Test fun `stable official release with an uploaded matching APK is accepted`() {
        val info = ReleaseInfo.parse(release().toString())!!
        assertEquals("v0.4.1",info.tag)
        assertEquals("${ReleaseInfo.REPOSITORY}/releases/tag/v0.4.1",info.page)
        assertTrue(info.version > AppVersion.parse("0.4.0")!!)
        assertFalse(info.version > AppVersion.parse("0.4.1")!!)
        assertFalse(info.version > AppVersion.parse("0.5.0")!!)
    }
    @Test fun `drafts prereleases and unsupported tag formats never prompt`() {
        assertNull(ReleaseInfo.parse(release().put("draft",true).toString()))
        assertNull(ReleaseInfo.parse(release().put("prerelease",true).toString()))
        assertNull(ReleaseInfo.parse(release("v0.4.1-beta").toString()))
        assertNull(ReleaseInfo.parse(release("release-0.4.1").toString()))
    }
    @Test fun `published unprefixed 0_6_0 release is offered to older installations`() {
        val json = release("0.6.0")
        val info = requireNotNull(ReleaseInfo.parse(json.toString()))
        assertEquals(AppVersion(0, 6, 0), info.version)
        assertEquals("0.6.0", info.tag)
        assertEquals("${ReleaseInfo.REPOSITORY}/releases/tag/0.6.0", info.page)
        assertEquals("${ReleaseInfo.REPOSITORY}/releases/download/0.6.0/Dust-and-Deadlifts-0.6.0.apk", info.apk)
        assertTrue(info.version > AppVersion(0, 5, 0))
        assertFalse(info.version > AppVersion(0, 6, 0))
        assertFalse(info.version > AppVersion(0, 6, 1))
    }
    @Test fun `both canonical tag formats retain strict download validation`() {
        for (tag in listOf("v0.6.0", "0.6.0")) {
            assertNotNull(ReleaseInfo.parse(release(tag).toString()))
            for (replacement in listOf(
                "${ReleaseInfo.REPOSITORY}/releases/download/${if (tag.startsWith("v")) "0.6.0" else "v0.6.0"}/Dust-and-Deadlifts-0.6.0.apk",
                "https://github.com/other/repo/releases/download/$tag/Dust-and-Deadlifts-0.6.0.apk",
                "${ReleaseInfo.REPOSITORY}/releases/download/$tag/Dust-and-Deadlifts-0.6.0.apk?redirect=evil"
            )) {
                val json = release(tag)
                json.getJSONArray("assets").getJSONObject(0).put("browser_download_url", replacement)
                assertNull(ReleaseInfo.parse(json.toString()))
            }
        }
        for (tag in listOf("v00.6.0", "00.6.0", "V0.6.0", "0.6.0+build", "0.6.0-beta", "0.6.0/other")) {
            assertNull(ReleaseInfo.parse(release(tag).toString()))
        }
    }
    @Test fun `source archives debug APKs incomplete and mismatched uploads are ignored`() {
        assertNull(ReleaseInfo.parse(release().put("assets",JSONArray()).toString()))
        for ((key,value) in listOf("name" to "app-debug.apk", "name" to "source.zip", "state" to "new", "size" to 0, "name" to "Dust-and-Deadlifts-0.4.0.apk")) {
            val json=release();json.getJSONArray("assets").getJSONObject(0).put(key,value)
            assertNull("$key=$value",ReleaseInfo.parse(json.toString()))
        }
    }
    @Test fun `release and download URLs are restricted to the configured repository`() {
        assertNull(ReleaseInfo.parse(release().put("html_url","https://example.com").toString()))
        for (url in listOf("http://github.com/Kvasir111/Dust-and-Deadlifts/releases/download/v0.4.1/Dust-and-Deadlifts-0.4.1.apk",
            "https://github.com.evil.test/update.apk", "https://github.com/other/repo/releases/download/v0.4.1/Dust-and-Deadlifts-0.4.1.apk",
            "${ReleaseInfo.REPOSITORY}/releases/download/v0.4.1/Dust-and-Deadlifts-0.4.1.apk?redirect=evil")) {
            val json=release();json.getJSONArray("assets").getJSONObject(0).put("browser_download_url",url)
            assertNull(url,ReleaseInfo.parse(json.toString()))
        }
    }
    @Test fun `unrelated assets do not hide a valid APK`() {
        val json=release();json.getJSONArray("assets").put(JSONObject().put("name","notes.txt"))
        assertNotNull(ReleaseInfo.parse(json.toString()))
    }
    @Test fun `automatic checks are limited to a day and recover from clock rollback`() {
        assertTrue(updateCheckDue(0,1000))
        assertFalse(updateCheckDue(1000,1001))
        assertFalse(updateCheckDue(1000,1000+UPDATE_INTERVAL_MILLIS-1))
        assertTrue(updateCheckDue(1000,1000+UPDATE_INTERVAL_MILLIS))
        assertTrue(updateCheckDue(2000,1000))
    }
}
