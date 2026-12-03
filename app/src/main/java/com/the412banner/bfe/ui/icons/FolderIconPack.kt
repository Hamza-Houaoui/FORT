package com.the412banner.bfe.ui.icons

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.preference.PreferenceManager
import com.the412banner.bfe.R

/** Semantic folder slots that every [FolderIconPack] supplies artwork for. */
enum class FolderKind {
    DEFAULT, OPEN, DOWNLOAD, PICTURES, MUSIC, MOVIES, DOCUMENTS, ANDROID, GAMES, BACKUPS
}

/**
 * Selectable folder icon packs shown in Settings → Appearance → Folder icons.
 *
 * Adding a new pack later only requires:
 *  1. Generating the 10 `ic_bfe_folder_<pack>*.xml` drawables via `scripts/icons/bfe_icons.py`
 *  2. Adding one enum entry here — the Settings picker and every file listing pick it up automatically.
 */
enum class FolderIconPack(
    val id: String,
    val label: String,
    @DrawableRes val defaultIcon: Int,
    @DrawableRes val openIcon: Int,
    @DrawableRes val downloadIcon: Int,
    @DrawableRes val picturesIcon: Int,
    @DrawableRes val musicIcon: Int,
    @DrawableRes val moviesIcon: Int,
    @DrawableRes val documentsIcon: Int,
    @DrawableRes val androidIcon: Int,
    @DrawableRes val gamesIcon: Int,
    @DrawableRes val backupsIcon: Int,
) {
    CLASSIC_AMBER(
        id = "classic_amber",
        label = "Classic Amber",
        defaultIcon = R.drawable.ic_bfe_folder,
        openIcon = R.drawable.ic_bfe_folder_open,
        downloadIcon = R.drawable.ic_bfe_folder_download,
        picturesIcon = R.drawable.ic_bfe_folder_pictures,
        musicIcon = R.drawable.ic_bfe_folder_music,
        moviesIcon = R.drawable.ic_bfe_folder_movies,
        documentsIcon = R.drawable.ic_bfe_folder_documents,
        androidIcon = R.drawable.ic_bfe_folder_android,
        gamesIcon = R.drawable.ic_bfe_folder_games,
        backupsIcon = R.drawable.ic_bfe_folder_backups,
    ),
    AURORA_GLASS_BLUE(
        id = "aurora_glass_blue",
        label = "Aurora Blue",
        defaultIcon = R.drawable.ic_bfe_folder_aurora_blue,
        openIcon = R.drawable.ic_bfe_folder_aurora_blue_open,
        downloadIcon = R.drawable.ic_bfe_folder_aurora_blue_download,
        picturesIcon = R.drawable.ic_bfe_folder_aurora_blue_pictures,
        musicIcon = R.drawable.ic_bfe_folder_aurora_blue_music,
        moviesIcon = R.drawable.ic_bfe_folder_aurora_blue_movies,
        documentsIcon = R.drawable.ic_bfe_folder_aurora_blue_documents,
        androidIcon = R.drawable.ic_bfe_folder_aurora_blue_android,
        gamesIcon = R.drawable.ic_bfe_folder_aurora_blue_games,
        backupsIcon = R.drawable.ic_bfe_folder_aurora_blue_backups,
    ),
    AURORA_GLASS_SLATE(
        id = "aurora_glass_slate",
        label = "Aurora Slate",
        defaultIcon = R.drawable.ic_bfe_folder_aurora_slate,
        openIcon = R.drawable.ic_bfe_folder_aurora_slate_open,
        downloadIcon = R.drawable.ic_bfe_folder_aurora_slate_download,
        picturesIcon = R.drawable.ic_bfe_folder_aurora_slate_pictures,
        musicIcon = R.drawable.ic_bfe_folder_aurora_slate_music,
        moviesIcon = R.drawable.ic_bfe_folder_aurora_slate_movies,
        documentsIcon = R.drawable.ic_bfe_folder_aurora_slate_documents,
        androidIcon = R.drawable.ic_bfe_folder_aurora_slate_android,
        gamesIcon = R.drawable.ic_bfe_folder_aurora_slate_games,
        backupsIcon = R.drawable.ic_bfe_folder_aurora_slate_backups,
    ),
    TITANIUM_SILVER(
        id = "titanium_silver",
        label = "Titanium",
        defaultIcon = R.drawable.ic_bfe_folder_titanium_silver,
        openIcon = R.drawable.ic_bfe_folder_titanium_silver_open,
        downloadIcon = R.drawable.ic_bfe_folder_titanium_silver_download,
        picturesIcon = R.drawable.ic_bfe_folder_titanium_silver_pictures,
        musicIcon = R.drawable.ic_bfe_folder_titanium_silver_music,
        moviesIcon = R.drawable.ic_bfe_folder_titanium_silver_movies,
        documentsIcon = R.drawable.ic_bfe_folder_titanium_silver_documents,
        androidIcon = R.drawable.ic_bfe_folder_titanium_silver_android,
        gamesIcon = R.drawable.ic_bfe_folder_titanium_silver_games,
        backupsIcon = R.drawable.ic_bfe_folder_titanium_silver_backups,
    ),
    GRAPHITE_CARBON(
        id = "graphite_carbon",
        label = "Graphite",
        defaultIcon = R.drawable.ic_bfe_folder_graphite_carbon,
        openIcon = R.drawable.ic_bfe_folder_graphite_carbon_open,
        downloadIcon = R.drawable.ic_bfe_folder_graphite_carbon_download,
        picturesIcon = R.drawable.ic_bfe_folder_graphite_carbon_pictures,
        musicIcon = R.drawable.ic_bfe_folder_graphite_carbon_music,
        moviesIcon = R.drawable.ic_bfe_folder_graphite_carbon_movies,
        documentsIcon = R.drawable.ic_bfe_folder_graphite_carbon_documents,
        androidIcon = R.drawable.ic_bfe_folder_graphite_carbon_android,
        gamesIcon = R.drawable.ic_bfe_folder_graphite_carbon_games,
        backupsIcon = R.drawable.ic_bfe_folder_graphite_carbon_backups,
    ),
    ;

    @DrawableRes
    fun iconFor(kind: FolderKind): Int = when (kind) {
        FolderKind.DEFAULT -> defaultIcon
        FolderKind.OPEN -> openIcon
        FolderKind.DOWNLOAD -> downloadIcon
        FolderKind.PICTURES -> picturesIcon
        FolderKind.MUSIC -> musicIcon
        FolderKind.MOVIES -> moviesIcon
        FolderKind.DOCUMENTS -> documentsIcon
        FolderKind.ANDROID -> androidIcon
        FolderKind.GAMES -> gamesIcon
        FolderKind.BACKUPS -> backupsIcon
    }

    companion object {
        val DEFAULT: FolderIconPack = AURORA_GLASS_BLUE

        fun byId(id: String?): FolderIconPack =
            entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/**
 * Persisted active [FolderIconPack]. Exposed as Compose state so switching packs in Settings
 * updates every folder icon across the app immediately without restarting.
 */
object FolderIconSettings {
    private const val PREF_PACK = "folder_icon_pack"

    var pack by mutableStateOf(FolderIconPack.DEFAULT)
        private set

    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        val prefs = PreferenceManager.getDefaultSharedPreferences(ctx)
        pack = FolderIconPack.byId(prefs.getString(PREF_PACK, null))
        loaded = true
    }

    fun setPack(ctx: Context, next: FolderIconPack) {
        pack = next
        loaded = true
        PreferenceManager.getDefaultSharedPreferences(ctx)
            .edit()
            .putString(PREF_PACK, next.id)
            .apply()
    }
}
