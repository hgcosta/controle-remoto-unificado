package br.com.controleunificado.ir

import android.content.Context
import android.hardware.ConsumerIrManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** Envia teclas para a TV pelo emissor infravermelho do celular (ConsumerIrManager). */
class IrTvController(context: Context) {

    enum class Result { OK, SEM_EMISSOR, TECLA_INEXISTENTE }

    private val ir = context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager

    val hasEmitter: Boolean = runCatching { ir?.hasIrEmitter() == true }.getOrDefault(false)

    // transmit() bloqueia durante o envio: uma thread só, na ordem dos toques.
    private val scope = CoroutineScope(SupervisorJob() + Executors.newSingleThreadExecutor().asCoroutineDispatcher())
    private val pending = AtomicInteger(0)
    private var toggle = false

    fun send(set: IrCodeSet, key: TvKey): Result {
        val manager = ir
        if (manager == null || !hasEmitter) return Result.SEM_EMISSOR
        val command = set.command(key) ?: return Result.TECLA_INEXISTENTE
        // Segurando volume/setas: descarta toques se a fila já estiver cheia, para não "atrasar" a TV.
        if (pending.get() >= MAX_PENDING) return Result.OK
        toggle = !toggle
        val signal = IrEncoder.encode(set, command, toggle)
        pending.incrementAndGet()
        scope.launch {
            try {
                manager.transmit(signal.carrierHz, signal.pattern)
            } catch (_: Exception) {
                // Alguns aparelhos recusam a frequência; não há o que fazer além de ignorar.
            } finally {
                pending.decrementAndGet()
            }
        }
        return Result.OK
    }

    private companion object {
        const val MAX_PENDING = 2
    }
}
