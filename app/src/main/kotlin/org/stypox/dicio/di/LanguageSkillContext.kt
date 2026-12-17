package org.stypox.dicio.di

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import org.dicio.numbers.ParserFormatter
import org.dicio.skill.context.SkillContext
import org.dicio.skill.context.SpeechOutputDevice
import org.dicio.skill.skill.SkillOutput
import org.dicio.skill.standard.util.MatchHelper
import java.util.Locale

/**
 * Fork: a [SkillContext] for an additional (non-primary) language. Everything is delegated to
 * [base], except for the language-dependent parts: [locale], [sentencesLanguage],
 * [parserFormatter], Android resources (so `ctx.android.getString()` returns strings in this
 * language) and [standardMatchHelper] (which caches tokenizations that depend on the language).
 */
class LanguageSkillContext(
    private val base: SkillContext,
    override val locale: Locale,
    override val sentencesLanguage: String,
) : SkillContext {

    override val android: Context = object : ContextWrapper(base.android) {
        // lazy, so that the base configuration is read after BaseActivity has applied the app locale
        private val localizedResources: Resources by lazy {
            val config = Configuration(base.android.resources.configuration)
            // `this@...` is needed: inside Configuration, `locale` is Configuration's own field
            config.setLocale(this@LanguageSkillContext.locale)
            base.android.createConfigurationContext(config).resources
        }

        override fun getResources(): Resources = localizedResources
    }

    override val parserFormatter: ParserFormatter? = try {
        ParserFormatter(locale)
    } catch (ignored: IllegalArgumentException) {
        null // locale not supported by dicio-numbers
    }

    override val speechOutputDevice: SpeechOutputDevice
        get() = base.speechOutputDevice

    override val previousOutput: SkillOutput?
        get() = base.previousOutput

    private var lastBaseMatchHelper: MatchHelper? = null
    private var lastMatchHelper: MatchHelper? = null

    override val standardMatchHelper: MatchHelper?
        get() = synchronized(this) {
            val baseHelper = base.standardMatchHelper
            if (baseHelper == null) {
                lastBaseMatchHelper = null
                lastMatchHelper = null
            } else if (baseHelper !== lastBaseMatchHelper) {
                lastBaseMatchHelper = baseHelper
                lastMatchHelper = MatchHelper(parserFormatter, baseHelper.userInput)
            }
            lastMatchHelper
        }
}
