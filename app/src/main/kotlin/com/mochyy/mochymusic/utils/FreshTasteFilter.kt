package com.mochyy.mochymusic.utils

import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.ArtistItem
import com.mochyy.mochymusic.module.catalog.CatalogItem
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.SongItem
import java.text.Normalizer

/**
 * Filters out Bolero / Nhạc vàng / Karaoke / Liên khúc / Nhạc sống spam from automatic Home
 * charts & recommendations so new/anonymous Vietnam listeners get fresh modern music instead.
 * Never applied to explicit user searches.
 */
object FreshTasteFilter {
    private val MARKS = Regex("\\p{M}+")

    private val BLOCKED_KEYWORDS = listOf(
        "bolero",
        "nhac vang",
        "nhac tru tinh",
        "tru tinh",
        "lien khuc",
        "lk ",
        "lk.",
        "nhac song",
        "ha tay",
        "organ",
        "cai luong",
        "tan co",
        "vong co",
        "quan ho",
        "cheo ",
        "karaoke",
        "beat karaoke",
        "nhac che",
        "nhac dam cuoi",
        "nhac que huong",
        "dan ca",
        "tinh khuc xua",
        "tinh ca xua",
        "hai ngoai",
        "paris by night",
        "thuy nga",
        "asia entertainment",
        "tuyen tap bolero",
        "tuyen tap nhac",
        "lien khuc nhac",
        "nhac linh",
        "nhac xua",
    )

    private val BLOCKED_ARTISTS = listOf(
        "quang le",
        "le quyen",
        "nhu quynh",
        "truong vu",
        "che linh",
        "manh quynh",
        "phi nhung",
        "duy khanh",
        "giao linh",
        "tuan vu",
        "ngoc son",
        "dan nguyen",
        "quang dung",
        "cam ly",
        "duong hong loan",
        "jang mi bolero",
        "quynh trang",
        "thien quang",
        "luu anh loan",
        "huong lan",
        "thanh tuyen",
        "phuong anh bolero",
        "to my",
    )

    private fun fold(raw: String): String {
        val norm = Normalizer.normalize(raw.lowercase().replace('đ', 'd'), Normalizer.Form.NFKD)
        return norm.replace(MARKS, " ").replace(Regex("\\s+"), " ").trim()
    }

    fun isUnwantedText(title: String, subtitle: String = ""): Boolean {
        com.mochyy.mochymusic.rust.RustCoreBridge.isUnwantedText(title, subtitle)?.let { return it }
        val text = " ${fold(title)} ${fold(subtitle)} "
        if (BLOCKED_KEYWORDS.any { kw -> kw in text }) return true
        if (BLOCKED_ARTISTS.any { a -> " $a " in text }) return true
        return false
    }

    fun isUnwanted(item: CatalogItem): Boolean {
        val subtitle = when (item) {
            is SongItem -> item.artists.joinToString(" ") { it.name }
            is AlbumItem -> item.artists.orEmpty().joinToString(" ") { it.name }
            is PlaylistItem -> item.author?.name.orEmpty()
            is ArtistItem -> item.title
        }
        return isUnwantedText(item.title, subtitle)
    }

    fun <T : CatalogItem> List<T>.filterFreshTaste(): List<T> =
        filterNot { isUnwanted(it) }
}
