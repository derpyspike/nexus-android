/*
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
package org.meshtastic.core.model

/** The known regions plus the ones the user saved, without repeats. */
fun meshCoreRegionsWith(saved: List<String>): List<MeshCoreRegion> =
    (MESHCORE_KNOWN_REGIONS + saved.map(MeshCoreRegion::hashtag)).distinctBy { it.name }

/** A region name found in the heard traffic, with how many different packets carried its code. */
data class MeshCoreRegionHit(val name: String, val packets: Int, val typed: Boolean) {
    /**
     * A transport code is only 16 bits, so one of the ~6 000 guessed names fits a given packet by chance about 9% of
     * the time. Two different packets, or a name the user typed, make a chance match very unlikely.
     */
    val likely: Boolean
        get() = typed || packets >= 2
}

/** What a region scan found: [hits] newest-tested first, and how many scoped packets no name explained. */
data class MeshCoreRegionScan(
    val scopedPackets: Int,
    val hits: List<MeshCoreRegionHit>,
    val unexplained: Int,
    /** Scoped packets left untested because the scan stops after [MeshCoreRegionScanner.MAX_UNKNOWN] unknown ones. */
    val skipped: Int,
)

/**
 * Finds the regions behind heard scoped floods by trying names: a region's key comes from its name alone, so every
 * candidate can be checked against each packet's transport code without being told anything.
 */
object MeshCoreRegionScanner {
    /** Most packets tried against the full candidate list; the rest only against names already found. */
    const val MAX_UNKNOWN = 40

    /**
     * Scans [frames]. [known] are tried first and counted like any other hit; [typed] are names the user asked for and
     * are tried before the guesses.
     */
    fun scan(
        frames: List<MeshCoreFrameInfo>,
        known: List<MeshCoreRegion>,
        typed: List<String> = emptyList(),
        guesses: List<MeshCoreRegion> = MeshCoreRegionCandidates.regions,
    ): MeshCoreRegionScan {
        // Copies of one flood relayed by different repeaters carry the same payload and so the same code: count once.
        val scoped =
            frames
                .filter { (it.transportCode ?: 0) != 0 }
                .distinctBy { Triple(it.payloadType, it.payload, it.transportCode) }
        val typedRegions = typed.map(MeshCoreRegion::hashtag)
        val typedNames = typedRegions.map { it.name }.toSet()
        val first = (typedRegions + known).distinctBy { it.name }
        val firstNames = first.map { it.name }.toSet()
        val rest = guesses.filter { it.name !in firstNames }
        val counts = linkedMapOf<String, Int>()
        val found = mutableListOf<MeshCoreRegion>()
        var unknownTried = 0
        var unexplained = 0
        var skipped = 0
        scoped.forEach { info ->
            val code = info.transportCode ?: return@forEach
            val fits = { region: MeshCoreRegion -> region.transportCode(info.payloadType, info.payload) == code }
            var match = (first + found).firstOrNull(fits)
            if (match == null) {
                if (unknownTried >= MAX_UNKNOWN) {
                    skipped++
                    return@forEach
                }
                unknownTried++
                match = rest.firstOrNull { it !in found && fits(it) }
            }
            if (match == null) {
                unexplained++
            } else {
                if (match !in found && match.name !in firstNames) found += match
                counts[match.name] = (counts[match.name] ?: 0) + 1
            }
        }
        val hits = counts.map { (name, packets) -> MeshCoreRegionHit(name, packets, typed = name in typedNames) }
        return MeshCoreRegionScan(
            scopedPackets = scoped.size,
            hits = hits.sortedByDescending { it.packets },
            unexplained = unexplained,
            skipped = skipped,
        )
    }
}

/**
 * Region names worth guessing: every ISO country code alone and with a compass part (`de-sued`, `es-norte`…), plus
 * Spanish and German regions and cities, continents and a few common words. Names are lower case, as MeshCore users
 * write them.
 */
object MeshCoreRegionCandidates {
    private const val COUNTRIES =
        "ad ae af ag ai al am ao aq ar as at au aw ax az ba bb bd be bf bg bh bi bj bl bm bn bo bq br bs " +
            "bt bv bw by bz ca cc cd cf cg ch ci ck cl cm cn co cr cu cv cw cx cy cz de dj dk dm do dz ec ee " +
            "eg eh er es et fi fj fk fm fo fr ga gb gd ge gf gg gh gi gl gm gn gp gq gr gs gt gu gw gy hk hm " +
            "hn hr ht hu id ie il im in io iq ir is it je jm jo jp ke kg kh ki km kn kp kr kw ky kz la lb lc " +
            "li lk lr ls lt lu lv ly ma mc md me mf mg mh mk ml mm mn mo mp mq mr ms mt mu mv mw mx my mz na " +
            "nc ne nf ng ni nl no np nr nu nz om pa pe pf pg ph pk pl pm pn pr ps pt pw py qa re ro rs ru rw " +
            "sa sb sc sd se sg sh si sj sk sl sm sn so sr ss st sv sx sy sz tc td tf tg th tj tk tl tm tn to " +
            "tr tt tv tw tz ua ug um us uy uz va vc ve vg vi vn vu wf ws ye yt za zm zw uk eu"

    private const val COMPASS =
        "north south east west central centro norte sur este oeste nord sued ost mitte noreste noroeste sureste " +
            "suroeste nordost nordwest suedost suedwest"

    private const val SPAIN =
        "madrid barcelona valencia sevilla andalucia catalunya cataluna galicia asturias cantabria euskadi " +
            "paisvasco navarra aragon rioja larioja castilla cyl clm castillayleon castillalamancha extremadura " +
            "murcia baleares canarias ceuta melilla zaragoza malaga bilbao alicante valladolid toledo guadalajara " +
            "segovia avila salamanca burgos leon granada cordoba cadiz huelva almeria jaen vigo coruna oviedo " +
            "santander pamplona logrono cuenca albacete ciudadreal caceres badajoz castellon tarragona girona " +
            "lleida huesca teruel soria palencia zamora ourense lugo pontevedra mallorca ibiza tenerife grancanaria " +
            "comunidadvalenciana alcala getafe mostoles leganes fuenlabrada alcobendas"

    private const val GERMANY =
        "bw by be bb hb hh he mv ni nw rp sl sn st sh th bayern berlin brandenburg bremen hamburg hessen " +
            "niedersachsen nrw rlp saarland sachsen sachsenanhalt thueringen schleswigholstein badenwuerttemberg " +
            "baden wuerttemberg schwaben franken pfalz allgaeu bodensee schwarzwald stuttgart muenchen koeln " +
            "frankfurt karlsruhe freiburg ulm heilbronn mannheim heidelberg pforzheim reutlingen tuebingen esslingen " +
            "ludwigsburg konstanz nuernberg augsburg dresden leipzig hannover duesseldorf dortmund essen bonn kiel " +
            "rostock"

    private const val GENERAL =
        "europe eu world global international america na sa asia africa oceania dach benelux nordic " +
            "scandinavia iberia iberica balkans baltic alps alpen mediterranean test testing local home mesh " +
            "meshcore public emergency"

    private fun words(text: String) = text.split(' ').filter { it.isNotBlank() }

    /** Every guessed name, without `#`. */
    val names: List<String> by lazy {
        val countries = words(COUNTRIES)
        val compass = words(COMPASS)
        val list = mutableListOf<String>()
        list += words(GENERAL)
        list += countries
        countries.forEach { country -> compass.forEach { list += "$country-$it" } }
        words(SPAIN).forEach {
            list += it
            list += "es-$it"
        }
        words(GERMANY).forEach {
            list += it
            list += "de-$it"
        }
        list.distinct()
    }

    /** [names] as regions, keys worked out once. */
    val regions: List<MeshCoreRegion> by lazy { names.map(MeshCoreRegion::hashtag) }
}
