package br.com.controleunificado.ir

/** Teclas da TV que o app sabe enviar (por IR ou pela rede). */
enum class TvKey {
    POWER, VOL_UP, VOL_DOWN, MUTE, CH_UP, CH_DOWN, SOURCE, MENU, HOME,
    UP, DOWN, LEFT, RIGHT, OK, BACK,
    N0, N1, N2, N3, N4, N5, N6, N7, N8, N9;

    companion object {
        fun number(n: Int): TvKey = entries[N0.ordinal + n.coerceIn(0, 9)]
    }
}

enum class IrProtocol { NEC, SAMSUNG32, SONY12, RC5, PANASONIC }

/**
 * Um "jogo de códigos" de controle remoto: protocolo + endereço + comando de cada tecla.
 * Teclas ausentes caem num equivalente (ex.: HOME → MENU) em [command].
 */
data class IrCodeSet(
    val brand: String,
    val protocol: IrProtocol,
    val address: Int,
    private val codes: Map<TvKey, Int>,
) {
    fun command(key: TvKey): Int? = codes[key] ?: when (key) {
        TvKey.HOME -> codes[TvKey.MENU]
        TvKey.MENU -> codes[TvKey.HOME]
        else -> null
    }
}

/**
 * Códigos IR de TV por marca. Testados no assistente "1/N" de Ajustes: o usuário toca em energia
 * e confirma se a TV respondeu.
 */
object IrCodes {

    private fun numbers(vararg cmds: Int) = cmds.withIndex().associate { (i, c) -> TvKey.number(i) to c }

    val sets: List<IrCodeSet> = listOf(
        // Samsung: protocolo Samsung32, endereço 0x07 (códigos "E0E0…").
        IrCodeSet(
            "Samsung", IrProtocol.SAMSUNG32, 0x07,
            mapOf(
                TvKey.POWER to 0x02, TvKey.VOL_UP to 0x07, TvKey.VOL_DOWN to 0x0B, TvKey.MUTE to 0x0F,
                TvKey.CH_UP to 0x12, TvKey.CH_DOWN to 0x10, TvKey.SOURCE to 0x01, TvKey.MENU to 0x1A,
                TvKey.HOME to 0x79, TvKey.UP to 0x60, TvKey.DOWN to 0x61, TvKey.LEFT to 0x65,
                TvKey.RIGHT to 0x62, TvKey.OK to 0x68, TvKey.BACK to 0x58,
            ) + numbers(0x11, 0x04, 0x05, 0x06, 0x08, 0x09, 0x0A, 0x0C, 0x0D, 0x0E),
        ),
        // LG: NEC, endereço 0x04 (códigos "20DF…").
        IrCodeSet(
            "LG", IrProtocol.NEC, 0x04,
            mapOf(
                TvKey.POWER to 0x08, TvKey.VOL_UP to 0x02, TvKey.VOL_DOWN to 0x03, TvKey.MUTE to 0x09,
                TvKey.CH_UP to 0x00, TvKey.CH_DOWN to 0x01, TvKey.SOURCE to 0x0B, TvKey.MENU to 0x43,
                TvKey.HOME to 0x7C, TvKey.UP to 0x40, TvKey.DOWN to 0x41, TvKey.LEFT to 0x07,
                TvKey.RIGHT to 0x06, TvKey.OK to 0x44, TvKey.BACK to 0x28,
            ) + numbers(0x10, 0x11, 0x12, 0x13, 0x14, 0x15, 0x16, 0x17, 0x18, 0x19),
        ),
        // Sony: SIRC 12 bits, aparelho 1.
        IrCodeSet(
            "Sony", IrProtocol.SONY12, 0x01,
            mapOf(
                TvKey.POWER to 21, TvKey.VOL_UP to 18, TvKey.VOL_DOWN to 19, TvKey.MUTE to 20,
                TvKey.CH_UP to 16, TvKey.CH_DOWN to 17, TvKey.SOURCE to 37, TvKey.MENU to 96,
                TvKey.UP to 116, TvKey.DOWN to 117, TvKey.LEFT to 52, TvKey.RIGHT to 51,
                TvKey.OK to 101, TvKey.BACK to 99,
            ) + numbers(9, 0, 1, 2, 3, 4, 5, 6, 7, 8),
        ),
        // Panasonic: Kaseikyo 48 bits (códigos "40040100…").
        IrCodeSet(
            "Panasonic", IrProtocol.PANASONIC, 0,
            mapOf(
                TvKey.POWER to 0xBC, TvKey.VOL_UP to 0x04, TvKey.VOL_DOWN to 0x84, TvKey.MUTE to 0x4C,
                TvKey.CH_UP to 0x2C, TvKey.CH_DOWN to 0xAC, TvKey.SOURCE to 0xA0, TvKey.MENU to 0x4A,
                TvKey.UP to 0x52, TvKey.DOWN to 0xD2, TvKey.LEFT to 0x72, TvKey.RIGHT to 0xF2,
                TvKey.OK to 0x92, TvKey.BACK to 0x2B,
            ) + numbers(0x98, 0x08, 0x88, 0x48, 0xC8, 0x28, 0xA8, 0x68, 0xE8, 0x18),
        ),
        // Philips: RC5, endereço 0.
        IrCodeSet(
            "Philips", IrProtocol.RC5, 0x00,
            mapOf(
                TvKey.POWER to 12, TvKey.VOL_UP to 16, TvKey.VOL_DOWN to 17, TvKey.MUTE to 13,
                TvKey.CH_UP to 32, TvKey.CH_DOWN to 33, TvKey.SOURCE to 56, TvKey.MENU to 48,
                TvKey.UP to 80, TvKey.DOWN to 81, TvKey.LEFT to 85, TvKey.RIGHT to 86,
                TvKey.OK to 87, TvKey.BACK to 10,
            ) + numbers(0, 1, 2, 3, 4, 5, 6, 7, 8, 9),
        ),
    )
}

/** Converte (protocolo, endereço, comando) no padrão liga/desliga em microssegundos do ConsumerIrManager. */
object IrEncoder {

    class Signal(val carrierHz: Int, val pattern: IntArray)

    fun encode(set: IrCodeSet, command: Int, toggle: Boolean): Signal = when (set.protocol) {
        IrProtocol.NEC -> pulseDistance(
            38_000, 9000, 4500,
            bytesLsb(set.address, set.address.inv(), command, command.inv()),
        )
        IrProtocol.SAMSUNG32 -> pulseDistance(
            38_000, 4500, 4500,
            bytesLsb(set.address, set.address, command, command.inv()),
        )
        IrProtocol.SONY12 -> sony12(set.address, command)
        IrProtocol.RC5 -> rc5(set.address, command, toggle)
        IrProtocol.PANASONIC -> panasonic(command)
    }

    /** Bits de cada byte, do menos para o mais significativo (ordem do NEC/Samsung). */
    private fun bytesLsb(vararg bytes: Int): List<Boolean> =
        bytes.flatMap { b -> (0 until 8).map { (b shr it) and 1 == 1 } }

    private fun pulseDistance(carrier: Int, headerMark: Int, headerSpace: Int, bits: List<Boolean>): Signal {
        val p = Pattern()
        p.mark(headerMark); p.space(headerSpace)
        bits.forEach { one -> p.mark(560); p.space(if (one) 1690 else 560) }
        p.mark(560); p.space(40_000)
        return Signal(carrier, p.build())
    }

    /** Sony SIRC 12 bits: 7 bits de comando + 5 de aparelho, enviado 3 vezes (exigido pelas TVs Sony). */
    private fun sony12(device: Int, command: Int): Signal {
        val p = Pattern()
        repeat(3) {
            var frame = 2400 + 600
            p.mark(2400); p.space(600)
            val bits = (0 until 7).map { (command shr it) and 1 == 1 } + (0 until 5).map { (device shr it) and 1 == 1 }
            bits.forEach { one ->
                val m = if (one) 1200 else 600
                p.mark(m); p.space(600)
                frame += m + 600
            }
            p.space((45_000 - frame).coerceAtLeast(600))
        }
        return Signal(40_000, p.build())
    }

    /** Philips RC5: Manchester, 1 = espaço→pulso, 0 = pulso→espaço, meio bit de 889 µs. */
    private fun rc5(address: Int, command: Int, toggle: Boolean): Signal {
        val bits = mutableListOf(true, command and 0x40 == 0, toggle)
        bits += (4 downTo 0).map { (address shr it) and 1 == 1 }
        bits += (5 downTo 0).map { (command shr it) and 1 == 1 }
        val p = Pattern()
        bits.forEach { one ->
            if (one) { p.space(889); p.mark(889) } else { p.mark(889); p.space(889) }
        }
        p.space(90_000)
        return Signal(36_000, p.build())
    }

    /** Panasonic (Kaseikyo): 0x4004 0x0100 + comando + verificação (comando XOR 0x01), MSB primeiro. */
    private fun panasonic(command: Int): Signal {
        val c = command and 0xFF
        val value = (0x40040100L shl 16) or (c.toLong() shl 8) or (c xor 0x01).toLong()
        val p = Pattern()
        p.mark(3456); p.space(1728)
        for (i in 47 downTo 0) {
            p.mark(432)
            p.space(if ((value shr i) and 1L == 1L) 1296 else 432)
        }
        p.mark(432); p.space(74_000)
        return Signal(37_000, p.build())
    }

    /** Acumula durações alternando pulso/espaço; o padrão sempre começa com pulso. */
    private class Pattern {
        private val out = ArrayList<Int>()

        fun mark(us: Int) = add(true, us)
        fun space(us: Int) = add(false, us)

        private fun add(on: Boolean, us: Int) {
            if (out.isEmpty() && !on) return
            val lastIsOn = out.size % 2 == 1
            if (out.isNotEmpty() && lastIsOn == on) out[out.size - 1] += us else out += us
        }

        fun build(): IntArray = out.toIntArray()
    }
}
