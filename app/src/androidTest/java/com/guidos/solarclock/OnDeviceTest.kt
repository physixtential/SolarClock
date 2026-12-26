package com.guidos.solarclock

import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import java.io.File
import java.util.regex.Pattern

/** Runs on a real Android: sets the wallpaper and places the widgets the way a person does, and photographs every step. */
@RunWith(AndroidJUnit4::class)
class OnDeviceTest {
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val app: Context = ApplicationProvider.getApplicationContext()
    private val wait = 30_000L

    /** What was on the screen when a step failed: a picture, and the list of everything Android says is there. */
    @get:Rule val watch = object : TestWatcher() {
        override fun failed(e: Throwable?, description: Description) {
            val folder = app.getExternalFilesDir(null)
            device.takeScreenshot(File(folder, "failed-${description.methodName}.png"))
            device.dumpWindowHierarchy(File(folder, "failed-${description.methodName}.xml"))
        }
    }

    @Before fun roseburgTime() { device.executeShellCommand("cmd alarm set-timezone America/Los_Angeles") }

    private fun picture(name: String) {
        Thread.sleep(2500)
        device.takeScreenshot(File(app.getExternalFilesDir(null), "$name.png"))
    }

    private fun find(words: String): UiObject2? = device.wait(Until.findObject(By.text(Pattern.compile(words, Pattern.CASE_INSENSITIVE))), wait)

    private fun scrollTo(words: String): UiObject2 {
        repeat(20) {
            device.findObject(By.text(Pattern.compile(words, Pattern.CASE_INSENSITIVE)))?.let { return it }
            device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight * 2 / 5, 25)
            Thread.sleep(600)
        }
        throw AssertionError("$words is nowhere on the page")
    }

    @Test fun theWholePage() {
        ActivityScenario.launch(SettingsActivity::class.java).use {
            assertNotNull(find("Set as wallpaper"))
            picture("1-page-top")
            scrollTo("Day before"); picture("2-page-day")
            scrollTo("Before sunset"); picture("3-page-year")
            scrollTo("Save location"); picture("4-page-end")
        }
    }

    @Test fun theWallpaper() {
        ActivityScenario.launch(SettingsActivity::class.java).use {
            find("Set as wallpaper")!!.click()
            val set = find("set( wallpaper)?|apply")
            picture("5-android-asks")
            assertNotNull("Android shows the preview", set)
            set!!.click()
            device.wait(Until.findObject(By.text(Pattern.compile("home( screen)? and lock screens?|set on (both|home and lock).*", Pattern.CASE_INSENSITIVE))), 8_000)?.click()
            Thread.sleep(3000)
        }
        device.pressHome()
        picture("6-wallpaper")
        assertEquals(app.packageName, WallpaperManager.getInstance(app).wallpaperInfo?.packageName)
    }

    @Test fun theWidgets() {
        val widgets = AppWidgetManager.getInstance(app)
        for ((button, kind) in listOf("Add the dial" to SolarWidgetProvider::class.java, "Add the slim bar" to StripWidgetProvider::class.java)) {
            ActivityScenario.launch(SettingsActivity::class.java).use {
                find("Set as wallpaper")
                scrollTo(button).click()
                val add = find("add( automatically| to home screen)?")
                assertNotNull("the home screen asks", add)
                add!!.click()
                Thread.sleep(3000)
            }
            assertTrue("$button worked", widgets.getAppWidgetIds(ComponentName(app, kind)).isNotEmpty())
        }
        device.pressHome()
        for (page in 1..3) {
            picture("7-home-screen-$page")
            device.swipe(device.displayWidth * 9 / 10, device.displayHeight / 2, device.displayWidth / 10, device.displayHeight / 2, 20)
        }
    }
}
