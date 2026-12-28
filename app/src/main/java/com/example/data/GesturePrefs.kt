package com.example.data

enum class GestureAction { NONE, SCREEN_OFF, GOOGLE_SEARCH, APP_DRAWER, CHECK_MESSAGES }

enum class HomeGesture { DOUBLE_TAP, SWIPE_LEFT, SWIPE_RIGHT, LONG_PRESS }

data class GesturePrefs(
    val doubleTap: GestureAction = GestureAction.SCREEN_OFF,
    val swipeLeft: GestureAction = GestureAction.GOOGLE_SEARCH,
    val swipeRight: GestureAction = GestureAction.NONE,
    val longPress: GestureAction = GestureAction.NONE
) {
    fun actionFor(gesture: HomeGesture): GestureAction = when (gesture) {
        HomeGesture.DOUBLE_TAP -> doubleTap
        HomeGesture.SWIPE_LEFT -> swipeLeft
        HomeGesture.SWIPE_RIGHT -> swipeRight
        HomeGesture.LONG_PRESS -> longPress
    }

    fun with(gesture: HomeGesture, action: GestureAction): GesturePrefs = when (gesture) {
        HomeGesture.DOUBLE_TAP -> copy(doubleTap = action)
        HomeGesture.SWIPE_LEFT -> copy(swipeLeft = action)
        HomeGesture.SWIPE_RIGHT -> copy(swipeRight = action)
        HomeGesture.LONG_PRESS -> copy(longPress = action)
    }
}
