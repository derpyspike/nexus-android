/*
 * Copyright (c) 2026 Meshtastic LLC
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
/*
 * Modified by Jentastic contributors in 2026; the git history has the details.
 * Copyright (c) 2026 Jentastic contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.meshtastic.buildlogic

import com.diffplug.gradle.spotless.SpotlessExtension
import org.gradle.api.Project

private const val MAX_LINE_LENGTH = 120
private const val NOT_JENTASTIC_HEADER =
    """\A(?!/\*\R \* Copyright \(c\) \d{4} Jentastic contributors\R)""" +
        """(?![\s\S]{0,2000}? \* Modified by Jentastic contributors)"""

internal fun Project.configureSpotless(extension: SpotlessExtension) {
    val ktlintVersion = libs.version("ktlint")
    val maxLineWidth = MAX_LINE_LENGTH
    // Isolated-Projects-safe root access — never reach through `rootProject`.
    val spotlessConfigDir = isolated.rootProject.projectDirectory.dir("config/spotless")
    extension.apply {
        ratchetFrom("origin/main")
        kotlin {
            target("src/*/kotlin/**/*.kt", "src/*/java/**/*.kt")
            targetExclude("**/build/**/*.kt")
            ktfmt(libs.version("ktfmt")).kotlinlangStyle().configure { it.setMaxWidth(maxLineWidth) }
            ktlint(ktlintVersion).setEditorConfigPath(spotlessConfigDir.file(".editorconfig").asFile.path)
            // Files Jentastic added carry "Jentastic contributors" over the same GPL text, and an upstream file it
            // changed has a second "Modified by Jentastic contributors" block under the Meshtastic one. Spotless allows
            // one header step per format, so it only maintains the plain Meshtastic header and leaves those two kinds
            // alone; detekt's AbsentOrWrongFileLicense checks them. A file with no header at all gets the Meshtastic
            // one, so write the Jentastic header by hand on a new file (config/spotless/copyright-jentastic.kt).
            licenseHeaderFile(spotlessConfigDir.file("copyright.kt").asFile).onlyIfContentMatches(NOT_JENTASTIC_HEADER)
        }
        kotlinGradle {
            target("**/*.gradle.kts")
            targetExclude("**/build/**", "**/dependencies/**")
            ktfmt(libs.version("ktfmt")).kotlinlangStyle().configure { it.setMaxWidth(maxLineWidth) }
            ktlint(ktlintVersion).setEditorConfigPath(spotlessConfigDir.file(".editorconfig").asFile.path)
            licenseHeaderFile(spotlessConfigDir.file("copyright.kts").asFile, "(^(?![\\/ ]\\*).*$)")
                .onlyIfContentMatches(NOT_JENTASTIC_HEADER)
        }
    }
}
