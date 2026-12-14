package dev.foxlauncher.feature.gestures.navigation

/**
 * The system's navigation buttons an older Fox showed to open an app the user listed with them
 * (task 9.7, ADR-24): back home, Fox hides them again if it was Fox that showed them. The list is
 * gone since the dot carries Back, Home and Recents in every app (ADR-31); only this record an
 * older version left is finished. Pure, so it is unit tested.
 */
object ButtonApps {

    /** Back home: hide them only when Fox showed them and they are not hidden already. */
    fun hideOnHome(shownByFox: Boolean, hiddenNow: Boolean?): Boolean = shownByFox && hiddenNow != true
}
