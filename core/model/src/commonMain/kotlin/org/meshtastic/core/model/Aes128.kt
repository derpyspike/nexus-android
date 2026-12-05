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
@file:Suppress("MagicNumber")

package org.meshtastic.core.model

/**
 * AES-128 in ECB mode (FIPS-197) in plain Kotlin, because common code has no platform cipher. ECB is what MeshCore uses
 * for every packet, so it is all the app needs.
 *
 * The S-box is a table lookup, so this is not hardened against timing attacks by code on the same device. Over the air
 * MeshCore's own design (ECB, a 2-byte MAC) is the weaker part.
 */
internal object Aes128 {
    const val BLOCK_SIZE = 16
    private const val KEY_SIZE = 16
    private const val ROUNDS = 10
    private const val EXPANDED_SIZE = BLOCK_SIZE * (ROUNDS + 1)
    private const val COLUMNS = 4

    private val sBox = IntArray(256)
    private val inverseSBox = IntArray(256)

    init {
        // The S-box is the multiplicative inverse in GF(2^8) followed by an affine transform; p walks the field by
        // multiplying by 3 while q divides by 3, so q is always the inverse of p.
        var p = 1
        var q = 1
        do {
            p = (p xor (p shl 1) xor (if (p and 0x80 != 0) 0x1B else 0)) and 0xFF
            q = (q xor (q shl 1)) and 0xFF
            q = (q xor (q shl 2)) and 0xFF
            q = (q xor (q shl 4)) and 0xFF
            if (q and 0x80 != 0) q = q xor 0x09
            val substituted = (q xor rotl8(q, 1) xor rotl8(q, 2) xor rotl8(q, 3) xor rotl8(q, 4) xor 0x63) and 0xFF
            sBox[p] = substituted
            inverseSBox[substituted] = p
        } while (p != 1)
        sBox[0] = 0x63
        inverseSBox[0x63] = 0
    }

    private fun rotl8(value: Int, shift: Int): Int = ((value shl shift) or (value shr (8 - shift))) and 0xFF

    private fun multiply(a: Int, b: Int): Int {
        var x = a
        var y = b
        var product = 0
        while (y != 0) {
            if (y and 1 != 0) product = product xor x
            x = (x shl 1) xor (if (x and 0x80 != 0) 0x11B else 0)
            y = y shr 1
        }
        return product and 0xFF
    }

    private fun expandKey(key: ByteArray): IntArray {
        val expanded = IntArray(EXPANDED_SIZE)
        for (i in 0 until KEY_SIZE) expanded[i] = key[i].toInt() and 0xFF
        var roundConstant = 1
        val word = IntArray(COLUMNS)
        for (i in KEY_SIZE until EXPANDED_SIZE step COLUMNS) {
            for (j in 0 until COLUMNS) word[j] = expanded[i - COLUMNS + j]
            if (i % KEY_SIZE == 0) {
                val first = word[0]
                word[0] = sBox[word[1]] xor roundConstant
                word[1] = sBox[word[2]]
                word[2] = sBox[word[3]]
                word[3] = sBox[first]
                roundConstant = multiply(roundConstant, 2)
            }
            for (j in 0 until COLUMNS) expanded[i + j] = expanded[i - KEY_SIZE + j] xor word[j]
        }
        return expanded
    }

    private fun addRoundKey(state: IntArray, expanded: IntArray, round: Int) {
        for (i in 0 until BLOCK_SIZE) state[i] = state[i] xor expanded[round * BLOCK_SIZE + i]
    }

    /** SubBytes and ShiftRows in one pass; the state is column-major, so byte `row + 4 * column`. */
    private fun shiftAndSubstitute(state: IntArray) {
        val old = state.copyOf()
        for (row in 0 until COLUMNS) {
            for (column in 0 until COLUMNS) {
                val from = row + COLUMNS * ((column + row) % COLUMNS)
                state[row + COLUMNS * column] = sBox[old[from]]
            }
        }
    }

    private fun mixColumns(state: IntArray) {
        for (column in 0 until COLUMNS) {
            val at = column * COLUMNS
            val a = state[at]
            val b = state[at + 1]
            val c = state[at + 2]
            val d = state[at + 3]
            state[at] = multiply(a, 2) xor multiply(b, 3) xor c xor d
            state[at + 1] = a xor multiply(b, 2) xor multiply(c, 3) xor d
            state[at + 2] = a xor b xor multiply(c, 2) xor multiply(d, 3)
            state[at + 3] = multiply(a, 3) xor b xor c xor multiply(d, 2)
        }
    }

    /**
     * Encrypts [plain] block by block (ECB). The last block is padded with zeros, as MeshCore does, so the result is
     * always a whole number of blocks. Returns null unless [key] is 16 bytes and [plain] is not empty.
     */
    fun encryptEcb(key: ByteArray, plain: ByteArray): ByteArray? {
        if (key.size != KEY_SIZE || plain.isEmpty()) return null
        val expanded = expandKey(key)
        val padded = plain.copyOf((plain.size + BLOCK_SIZE - 1) / BLOCK_SIZE * BLOCK_SIZE)
        val cipher = ByteArray(padded.size)
        val state = IntArray(BLOCK_SIZE)
        for (block in padded.indices step BLOCK_SIZE) {
            for (i in 0 until BLOCK_SIZE) state[i] = padded[block + i].toInt() and 0xFF
            addRoundKey(state, expanded, 0)
            for (round in 1 until ROUNDS) {
                shiftAndSubstitute(state)
                mixColumns(state)
                addRoundKey(state, expanded, round)
            }
            shiftAndSubstitute(state)
            addRoundKey(state, expanded, ROUNDS)
            for (i in 0 until BLOCK_SIZE) cipher[block + i] = state[i].toByte()
        }
        return cipher
    }

    /** Undoes ShiftRows and SubBytes in one pass; the state is column-major, so byte `row + 4 * column`. */
    private fun inverseShiftAndSubstitute(state: IntArray) {
        val old = state.copyOf()
        for (row in 0 until COLUMNS) {
            for (column in 0 until COLUMNS) {
                val from = row + COLUMNS * ((column - row + COLUMNS) % COLUMNS)
                state[row + COLUMNS * column] = inverseSBox[old[from]]
            }
        }
    }

    private fun inverseMixColumns(state: IntArray) {
        for (column in 0 until COLUMNS) {
            val at = column * COLUMNS
            val a = state[at]
            val b = state[at + 1]
            val c = state[at + 2]
            val d = state[at + 3]
            state[at] = multiply(a, 14) xor multiply(b, 11) xor multiply(c, 13) xor multiply(d, 9)
            state[at + 1] = multiply(a, 9) xor multiply(b, 14) xor multiply(c, 11) xor multiply(d, 13)
            state[at + 2] = multiply(a, 13) xor multiply(b, 9) xor multiply(c, 14) xor multiply(d, 11)
            state[at + 3] = multiply(a, 11) xor multiply(b, 13) xor multiply(c, 9) xor multiply(d, 14)
        }
    }

    /**
     * Decrypts [cipher] block by block (ECB, no padding removed). Returns null unless [key] is 16 bytes and [cipher] is
     * a whole number of blocks.
     */
    fun decryptEcb(key: ByteArray, cipher: ByteArray): ByteArray? {
        if (key.size != KEY_SIZE || cipher.isEmpty() || cipher.size % BLOCK_SIZE != 0) return null
        val expanded = expandKey(key)
        val plain = ByteArray(cipher.size)
        val state = IntArray(BLOCK_SIZE)
        for (block in cipher.indices step BLOCK_SIZE) {
            for (i in 0 until BLOCK_SIZE) state[i] = cipher[block + i].toInt() and 0xFF
            addRoundKey(state, expanded, ROUNDS)
            for (round in ROUNDS - 1 downTo 1) {
                inverseShiftAndSubstitute(state)
                addRoundKey(state, expanded, round)
                inverseMixColumns(state)
            }
            inverseShiftAndSubstitute(state)
            addRoundKey(state, expanded, 0)
            for (i in 0 until BLOCK_SIZE) plain[block + i] = state[i].toByte()
        }
        return plain
    }
}
