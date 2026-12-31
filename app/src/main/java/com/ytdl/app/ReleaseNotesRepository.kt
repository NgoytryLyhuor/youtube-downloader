package com.ytdl.app

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes

data class ReleaseHighlight(
    @DrawableRes val iconRes: Int,
    @StringRes val titleRes: Int,
    @StringRes val descriptionRes: Int,
    val isNew: Boolean = false
)

data class ReleaseNote(
    val versionCode: Int,
    val versionName: String,
    @StringRes val titleRes: Int,
    @StringRes val summaryRes: Int,
    val highlights: List<ReleaseHighlight>
)

object ReleaseNotesRepository {

    val releases: List<ReleaseNote> = listOf(
        ReleaseNote(
            versionCode = 6,
            versionName = "1.2.2",
            titleRes = R.string.whats_new_main_title,
            summaryRes = R.string.whats_new_main_subtitle,
            highlights = listOf(
                ReleaseHighlight(
                    iconRes = R.drawable.ic_nav_download,
                    titleRes = R.string.whats_new_feat_dashboard_title,
                    descriptionRes = R.string.whats_new_feat_dashboard_desc,
                    isNew = true
                ),
                ReleaseHighlight(
                    iconRes = R.drawable.ic_nav_queue,
                    titleRes = R.string.whats_new_feat_perf_title,
                    descriptionRes = R.string.whats_new_feat_perf_desc,
                    isNew = true
                ),
                ReleaseHighlight(
                    iconRes = R.drawable.ic_nav_library,
                    titleRes = R.string.whats_new_feat_library_title,
                    descriptionRes = R.string.whats_new_feat_library_desc,
                    isNew = false
                ),
                ReleaseHighlight(
                    iconRes = R.drawable.ic_nav_settings,
                    titleRes = R.string.whats_new_feat_backup_title,
                    descriptionRes = R.string.whats_new_feat_backup_desc,
                    isNew = true
                ),
                ReleaseHighlight(
                    iconRes = R.drawable.ic_check,
                    titleRes = R.string.whats_new_feat_apk_title,
                    descriptionRes = R.string.whats_new_feat_apk_desc,
                    isNew = true
                )
            )
        )
    )

    fun latestRelease(): ReleaseNote = releases.first()

    fun releaseForVersion(versionCode: Int): ReleaseNote =
        releases.firstOrNull { it.versionCode == versionCode } ?: latestRelease()

    fun shouldShowAutomatically(
        lastSeenVersionCode: Int,
        currentVersionCode: Int,
        isDownloadRunning: Boolean,
        isExistingUser: Boolean = false
    ): Boolean {
        if (isDownloadRunning) return false
        if (lastSeenVersionCode in 1 until currentVersionCode) return true
        return lastSeenVersionCode == 0 && isExistingUser
    }

    fun hasUnseenUpdate(lastSeenVersionCode: Int, currentVersionCode: Int): Boolean =
        lastSeenVersionCode in 1 until currentVersionCode
}
