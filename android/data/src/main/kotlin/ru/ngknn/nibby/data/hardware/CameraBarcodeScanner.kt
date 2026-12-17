package ru.ngknn.nibby.data.hardware

import android.content.Context
import android.view.View
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageProxy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.repository.BarcodeScanner
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import ru.ngknn.nibby.domain.model.Barcode as ProductBarcode

/** Связывает предварительный просмотр камеры с потоком распознанных кодов */
@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
class CameraBarcodeScanner
    @Inject
    constructor() : BarcodeScanner {
        private val session = MutableStateFlow<Session?>(null)

        override fun codes() = session.flatMapLatest { it?.results?.receiveAsFlow() ?: emptyFlow() }

        /** Привязывает камеру к жизненному циклу текущего экрана */
        fun attach(
            context: Context,
            owner: LifecycleOwner,
        ): View {
            session.value?.close()
            val next = Session(context)
            session.value = next
            val executor = ContextCompat.getMainExecutor(context)
            next.camera.initializationFuture.addListener({
                if (session.value === next) {
                    try {
                        next.camera.initializationFuture.get()
                        val selector =
                            when {
                                next.camera.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                                next.camera.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                                else -> null
                            }
                        if (selector == null) {
                            next.report(Outcome.Failure(DomainError.CameraUnavailable))
                        } else {
                            next.camera.cameraSelector = selector
                            next.camera.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
                            next.camera.setImageAnalysisAnalyzer(next.analysisExecutor, next::analyze)
                            next.camera.bindToLifecycle(owner)
                            next.preview.controller = next.camera
                        }
                    } catch (_: SecurityException) {
                        next.report(Outcome.Failure(DomainError.CameraPermissionDenied))
                    } catch (_: Exception) {
                        next.report(Outcome.Failure(DomainError.CameraUnavailable))
                    }
                }
            }, executor)
            return next.preview
        }

        /** Освобождает ресурсы при удалении предварительного просмотра */
        fun detach(view: View) {
            val current = session.value ?: return
            if (current.preview === view) {
                session.value = null
                current.close()
            }
        }

        private class Session(
            context: Context,
        ) {
            val preview = PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE }
            val camera = LifecycleCameraController(context)
            val results = Channel<Outcome<String>>(1)
            private val executor = ContextCompat.getMainExecutor(context)
            val analysisExecutor = Executors.newSingleThreadExecutor()
            private val decoder = BarcodeFrameDecoder()

            @Volatile private var finished = false

            @Volatile private var closed = false

            fun analyze(frame: ImageProxy) {
                try {
                    if (finished || closed) return
                    val plane = frame.planes.first()
                    val code =
                        decoder.decode(
                            plane.buffer,
                            plane.rowStride,
                            plane.pixelStride,
                            frame.width,
                            frame.height,
                            frame.imageInfo.rotationDegrees,
                        )
                    if (code != null && runCatching { ProductBarcode(code) }.isSuccess) {
                        executor.execute { report(Outcome.Success(code)) }
                    }
                } catch (_: RuntimeException) {
                    executor.execute { report(Outcome.Failure(DomainError.CameraUnavailable)) }
                } finally {
                    frame.close()
                }
            }

            fun report(outcome: Outcome<String>) {
                if (finished || closed) return
                finished = true
                results.trySend(outcome)
                camera.clearImageAnalysisAnalyzer()
            }

            fun close() {
                closed = true
                camera.clearImageAnalysisAnalyzer()
                preview.controller = null
                camera.unbind()
                analysisExecutor.shutdown()
                results.close()
            }
        }
    }

/** Подключает аппаратный источник штрихкодов */
@Module
@InstallIn(SingletonComponent::class)
interface CameraModule {
    /** Источник кадров для сценария сканирования */
    @Binds
    fun bindScanner(scanner: CameraBarcodeScanner): BarcodeScanner
}
