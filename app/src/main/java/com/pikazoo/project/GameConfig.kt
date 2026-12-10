package com.pikazoo.project

/**
 * Every game-dependent value lives in this file and nowhere else.
 *
 * Source:  PIKAZOO PROJECT 4.7 Frontend Guide (given by the user) and the
 *          applicationId lines of the PBC COPIER 4.7 build.gradle.kts files (user upload).
 * Kind:    absolute runtime paths and package names on the device (not file offsets or RVAs).
 * Status:  not checked on a device by the author of this file.
 */
enum class GameVersion(val packageName: String) {
    GLOBAL("com.tencent.ig"),
    KOREA("com.pubg.krmobile"),
    FLASH("com.tencent.igfit")
}

object GameConfig {
    /** Zip inside the app assets, used by "Add 4.7 Resources". */
    const val RESOURCES_ASSET = "resources.zip"

    /** Zip inside the app assets, used by "Apply Smoother". */
    const val SMOOTHER_ASSET = "sav.zip"
}

object GamePaths {
    const val DATA_ROOT = "/storage/emulated/0/Android/data"

    private const val SAVED_REL = "files/UE4Game/ShadowTrackerExtra/ShadowTrackerExtra/Saved"

    /** Must exist before anything is written: it only exists when the game is installed and was opened once. */
    fun packageDir(v: GameVersion): String = "$DATA_ROOT/${v.packageName}"

    /** Target of "Add 4.7 Resources". */
    fun savedDir(v: GameVersion): String = "${packageDir(v)}/$SAVED_REL"

    /** Target of "Apply Smoother". */
    fun saveGamesDir(v: GameVersion): String = "${savedDir(v)}/SaveGames"
}
