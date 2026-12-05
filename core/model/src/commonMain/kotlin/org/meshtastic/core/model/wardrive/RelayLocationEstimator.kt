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
package org.meshtastic.core.model.wardrive

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/** One reception: where the phone was and how strong the signal arrived. */
data class SignalSample(val latitude: Double, val longitude: Double, val rssi: Int)

enum class EstimateQuality {
    /** Enough spread-out receptions for the fit to pin a location. */
    GOOD,

    /** A best guess only: too few positions, all on one line, or a fit that ran to the edge of what was searched. */
    ROUGH,
}

/**
 * Where a transmitter probably is. [radiusMeters] is the size of the area that explains the receptions about as well as
 * the best point, not a guarantee. [positions] counts distinct places heard from, which matters more than [samples].
 */
data class LocationEstimate(
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Double,
    val quality: EstimateQuality,
    val samples: Int,
    val positions: Int,
    /** Fitted path-loss exponent, or null when there was too little data to fit one. */
    val pathLossExponent: Double? = null,
)

/**
 * Estimates a transmitter's position from RSSI readings taken at known places.
 *
 * RSSI falls with the logarithm of distance: `rssi = a - 10 n log10(d)`. For any candidate position the best `a` and
 * `n` follow from a straight-line fit, so the search is only over position: a coarse grid over the area around the
 * readings, then finer grids around the best cell. The result is the position whose fitted curve leaves the smallest
 * error. Terrain, antennas and fading are ignored, so the answer is an estimate, never a fix.
 */
@Suppress("MagicNumber", "TooManyFunctions")
object RelayLocationEstimator {
    private const val EARTH_RADIUS = 6_371_000.0
    private const val CELL_METERS = 25.0
    private const val MIN_DISTANCE = 10.0
    private const val GRID = 41
    private const val LEVELS = 4
    private const val ZOOM = 4.0
    private const val MIN_EXPONENT = 1.6
    private const val MAX_EXPONENT = 5.0
    private const val DEFAULT_EXPONENT = 2.7
    private const val MIN_FIT_POSITIONS = 4
    private const val GOOD_POSITIONS = 8
    private const val MIN_SPREAD = 150.0
    private const val MIN_MARGIN = 2_000.0
    private const val MAX_MARGIN = 30_000.0
    private const val FALLBACK_RADIUS = 500.0
    private const val ROUGH_RADIUS = 2_000.0
    private const val COLLINEAR_RATIO = 0.02

    private class Cell(val x: Double, val y: Double, val rssi: Double)

    private class Fit(val x: Double, val y: Double, val error: Double, val exponent: Double, val clamped: Boolean)

    fun estimate(samples: List<SignalSample>): LocationEstimate? =
        if (samples.isEmpty()) null else estimateFrom(samples)

    /**
     * The outcome of the grid search: the best fit, whether it sat on the edge of the area searched, and its radius.
     */
    private class Search(val best: Fit, val onEdge: Boolean, val radius: Double)

    private fun estimateFrom(samples: List<SignalSample>): LocationEstimate {
        val lat0 = samples.sumOf { it.latitude } / samples.size
        val lon0 = samples.sumOf { it.longitude } / samples.size
        val metersPerLat = EARTH_RADIUS * PI / 180.0
        val metersPerLon = metersPerLat * cos(lat0 * PI / 180.0).coerceAtLeast(1e-6)
        val cells = bin(samples, lat0, lon0, metersPerLat, metersPerLon)
        val centroid = weightedCentroid(cells)
        val width = cells.maxOf { it.x } - cells.minOf { it.x }
        val height = cells.maxOf { it.y } - cells.minOf { it.y }
        val spread = sqrt(width * width + height * height)
        val search = if (cells.size < MIN_FIT_POSITIONS) null else search(cells, centroid, width, height, spread)

        val x = search?.best?.x ?: centroid.first
        val y = search?.best?.y ?: centroid.second
        val rough =
            search == null ||
                cells.size < GOOD_POSITIONS ||
                spread < MIN_SPREAD ||
                search.onEdge ||
                search.best.clamped ||
                search.radius > ROUGH_RADIUS ||
                isCollinear(cells)
        return LocationEstimate(
            latitude = lat0 + y / metersPerLat,
            longitude = lon0 + x / metersPerLon,
            // Too few positions to fit: the centre of what was heard, with a radius that says how little that is.
            radiusMeters = search?.let { max(it.radius, CELL_METERS) } ?: max(spread, FALLBACK_RADIUS),
            quality = if (rough) EstimateQuality.ROUGH else EstimateQuality.GOOD,
            samples = samples.size,
            positions = cells.size,
            pathLossExponent = search?.best?.exponent,
        )
    }

    /** Coarse grid over the readings and a wide margin around them, then finer grids around the best cell. */
    private fun search(
        cells: List<Cell>,
        centroid: Pair<Double, Double>,
        width: Double,
        height: Double,
        spread: Double,
    ): Search {
        var centerX = (cells.maxOf { it.x } + cells.minOf { it.x }) / 2
        var centerY = (cells.maxOf { it.y } + cells.minOf { it.y }) / 2
        var half = max(width, height) / 2 + (spread * 3).coerceIn(MIN_MARGIN, MAX_MARGIN)
        var best = fitAt(cells, centroid.first, centroid.second)
        var onEdge = false
        var radius = 0.0
        for (level in 0 until LEVELS) {
            val step = 2 * half / (GRID - 1)
            val fits =
                List(GRID * GRID) { index ->
                    fitAt(cells, centerX - half + (index % GRID) * step, centerY - half + (index / GRID) * step)
                }
            val winnerIndex = fits.indices.minBy { fits[it].error }
            if (fits[winnerIndex].error <= best.error) best = fits[winnerIndex]
            if (level == 0) {
                val ix = winnerIndex % GRID
                val iy = winnerIndex / GRID
                onEdge = ix == 0 || iy == 0 || ix == GRID - 1 || iy == GRID - 1
            }
            if (level <= 1) radius = max(radius, confidenceRadius(fits, best, cells.size, step))
            centerX = best.x
            centerY = best.y
            half = max(half / ZOOM, step)
        }
        return Search(best, onEdge, radius)
    }

    /** Averages readings that fall in the same 25 m square, so a parked phone does not outweigh a whole drive. */
    private fun bin(
        samples: List<SignalSample>,
        lat0: Double,
        lon0: Double,
        metersPerLat: Double,
        metersPerLon: Double,
    ): List<Cell> = samples
        .groupBy { sample ->
            val x = (sample.longitude - lon0) * metersPerLon
            val y = (sample.latitude - lat0) * metersPerLat
            floor(x / CELL_METERS).toLong() to floor(y / CELL_METERS).toLong()
        }
        .map { (_, group) ->
            Cell(
                x = group.sumOf { (it.longitude - lon0) * metersPerLon } / group.size,
                y = group.sumOf { (it.latitude - lat0) * metersPerLat } / group.size,
                rssi = group.sumOf { it.rssi.toDouble() } / group.size,
            )
        }

    /** Centre of the readings weighted by received power, the starting guess and the fallback. */
    private fun weightedCentroid(cells: List<Cell>): Pair<Double, Double> {
        val strongest = cells.maxOf { it.rssi }
        var sum = 0.0
        var x = 0.0
        var y = 0.0
        for (cell in cells) {
            val weight = 10.0.pow((cell.rssi - strongest) / 10.0)
            sum += weight
            x += cell.x * weight
            y += cell.y * weight
        }
        return x / sum to y / sum
    }

    /** Least-squares `a` and `n` for a transmitter at ([x], [y]) and the squared error they leave. */
    private fun fitAt(cells: List<Cell>, x: Double, y: Double): Fit {
        val count = cells.size
        val u = DoubleArray(count)
        var meanU = 0.0
        var meanR = 0.0
        for (i in 0 until count) {
            val dx = cells[i].x - x
            val dy = cells[i].y - y
            u[i] = -10.0 * log10(sqrt(dx * dx + dy * dy + MIN_DISTANCE * MIN_DISTANCE))
            meanU += u[i]
            meanR += cells[i].rssi
        }
        meanU /= count
        meanR /= count
        var cov = 0.0
        var varU = 0.0
        for (i in 0 until count) {
            cov += (u[i] - meanU) * (cells[i].rssi - meanR)
            varU += (u[i] - meanU) * (u[i] - meanU)
        }
        val raw = if (varU < 1e-9) DEFAULT_EXPONENT else cov / varU
        val exponent = raw.coerceIn(MIN_EXPONENT, MAX_EXPONENT)
        val intercept = meanR - exponent * meanU
        var error = 0.0
        for (i in 0 until count) {
            val residual = cells[i].rssi - (intercept + exponent * u[i])
            error += residual * residual
        }
        return Fit(x, y, error, exponent, clamped = abs(raw - exponent) > 1e-9)
    }

    /** RMS distance from the best point to every grid cell that fits nearly as well as it does. */
    private fun confidenceRadius(fits: List<Fit>, best: Fit, positions: Int, step: Double): Double {
        val freedom = (positions - MIN_FIT_POSITIONS).coerceAtLeast(1)
        val threshold = max(best.error, 1e-6) * (1 + 6.0 / freedom)
        var sum = 0.0
        var count = 0
        for (fit in fits) {
            if (fit.error <= threshold) {
                val dx = fit.x - best.x
                val dy = fit.y - best.y
                sum += dx * dx + dy * dy
                count++
            }
        }
        return if (count == 0) step else max(sqrt(sum / count), step / 2)
    }

    /** True when the positions lie along one line, which leaves the side of the line the transmitter is on open. */
    private fun isCollinear(cells: List<Cell>): Boolean {
        val meanX = cells.sumOf { it.x } / cells.size
        val meanY = cells.sumOf { it.y } / cells.size
        var sxx = 0.0
        var syy = 0.0
        var sxy = 0.0
        for (cell in cells) {
            sxx += (cell.x - meanX) * (cell.x - meanX)
            syy += (cell.y - meanY) * (cell.y - meanY)
            sxy += (cell.x - meanX) * (cell.y - meanY)
        }
        val trace = sxx + syy
        if (trace < 1e-9) return true
        val root = sqrt(((sxx - syy) / 2).pow(2) + sxy * sxy)
        val small = trace / 2 - root
        val large = trace / 2 + root
        return small / large < COLLINEAR_RATIO
    }
}
