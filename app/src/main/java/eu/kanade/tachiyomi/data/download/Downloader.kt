package eu.kanade.tachiyomi.data.download

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.net.toUri
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.cache.ChapterCache
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.data.download.model.DownloadQueue
import eu.kanade.tachiyomi.ui.inkshelf.shell.InkShelf2AlternativePages
import eu.kanade.tachiyomi.data.library.LibraryUpdateJob
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.source.SourceManager
import eu.kanade.tachiyomi.source.UnmeteredSource
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.util.chapter.ChapterUtil.Companion.preferredChapterName
import eu.kanade.tachiyomi.util.storage.DiskUtil
import eu.kanade.tachiyomi.util.storage.DiskUtil.NOMEDIA_FILE
import eu.kanade.tachiyomi.util.storage.saveTo
import eu.kanade.tachiyomi.util.system.ImageUtil
import eu.kanade.tachiyomi.util.system.launchIO
import eu.kanade.tachiyomi.util.system.launchNow
import eu.kanade.tachiyomi.util.system.withIOContext
import eu.kanade.tachiyomi.util.system.withUIContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapMerge
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import eu.kanade.tachiyomi.ui.inkshelf.shell.ArcAchievementShelf
import eu.kanade.tachiyomi.ui.inkshelf.shell.ArcCollectibleCover
import timber.log.Timber
import uy.kohesive.injekt.injectLazy
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.time.Duration.Companion.seconds

/**
 * This class is the one in charge of downloading chapters.
 *
 * Its [queue] contains the list of chapters to download. In order to download them, the downloader
 * job must be running - it picks what to work on off the queue's own state, so adding to the queue
 * is enough to have it start on them.
 *
 * The queue manipulation must be done in one thread (currently the main thread) to avoid unexpected
 * behavior, but it's safe to read it from multiple threads.
 *
 * @param context the application context.
 * @param provider the downloads directory provider.
 * @param cache the downloads cache, used to add the downloads to the cache after their completion.
 * @param sourceManager the source manager.
 */
class Downloader(
    private val context: Context,
    private val provider: DownloadProvider,
    private val cache: DownloadCache,
    private val sourceManager: SourceManager,
) {
    private val preferences: PreferencesHelper by injectLazy()
    private val chapterCache: ChapterCache by injectLazy()

    /**
     * Store for persisting downloads across restarts.
     */
    private val store = DownloadStore(context, sourceManager)

    /**
     * Queue where active downloads are kept.
     */
    val queue = DownloadQueue(store)

    private val handler = Handler(Looper.getMainLooper())

    /**
     * Notifier for the downloader state and progress.
     */
    private val notifier by lazy { DownloadNotifier(context) }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Job deciding what to download and running it.
     */
    private var downloaderJob: Job? = null

    /**
     * Whether the downloader is running.
     */
    val isRunning: Boolean
        get() = downloaderJob?.isActive == true

    /**
     * Whether the downloader is paused
     */
    @Volatile
    var isPaused: Boolean = false

    init {
        launchNow {
            val chapters = async { store.restore() }
            queue.addAll(chapters.await())
            DownloadJob.callListeners()
        }
    }

    /**
     * Starts the downloader. It doesn't do anything if it's already running or there isn't anything
     * to download.
     *
     * @return true if the downloader is started, false otherwise.
     */
    fun start(): Boolean {
        if (isRunning || queue.isEmpty()) {
            return false
        }

        val pending = queue.filter { it.status != Download.State.DOWNLOADED }
        pending.forEach { if (it.status != Download.State.QUEUE) it.status = Download.State.QUEUE }

        isPaused = false

        // Statuses first: the job picks its first batch off the queue as it starts
        launchDownloaderJob()
        return pending.isNotEmpty()
    }

    /**
     * Stops the downloader.
     */
    fun stop(reason: String? = null) {
        cancelDownloaderJob()
        queue
            .filter { it.status == Download.State.DOWNLOADING }
            .forEach { it.status = Download.State.ERROR }

        if (reason != null) {
            notifier.onWarning(reason)
            return
        }

        DownloadJob.stop(context)
        if (isPaused && queue.isNotEmpty()) {
            handler.postDelayed({ notifier.onDownloadPaused() }, 150)
        } else {
            notifier.dismiss()
        }
        DownloadJob.callListeners(false)
        isPaused = false
    }

    /**
     * Pauses the downloader
     */
    fun pause() {
        cancelDownloaderJob()
        queue
            .filter { it.status == Download.State.DOWNLOADING }
            .forEach { it.status = Download.State.QUEUE }
        isPaused = true
    }

    /**
     * Removes everything from the queue.
     *
     * @param isNotification value that determines if status is set (needed for view updates)
     */
    fun clearQueue(isNotification: Boolean = false) {
        cancelDownloaderJob()

        // Needed to update the chapter view
        if (isNotification) {
            queue
                .filter { it.status == Download.State.QUEUE }
                .forEach { it.status = Download.State.NOT_DOWNLOADED }
        }
        queue.clear()
        notifier.dismiss()
    }

    /**
     * Removes everything from the queue for a certain manga
     *
     * @param isNotification value that determines if status is set (needed for view updates)
     */
    fun clearQueue(
        manga: Manga,
        isNotification: Boolean = false,
    ) {
        // Needed to update the chapter view
        if (isNotification) {
            queue
                .filter { it.status == Download.State.QUEUE && it.manga.id == manga.id }
                .forEach { it.status = Download.State.NOT_DOWNLOADED }
        }
        queue.remove(manga)
        if (queue.isEmpty()) {
            if (DownloadJob.isRunning(context)) DownloadJob.stop(context)
            stop()
        }
        notifier.dismiss()
    }

    /**
     * Starts the job that decides what to download and runs it: one chapter at a time per source,
     * across at most as many sources as the concurrency setting allows. Recomputed whenever the
     * queue changes, the setting changes, or an active download errors - that last one frees up
     * its source for the next chapter without the queue itself having changed.
     */
    private fun launchDownloaderJob() {
        if (isRunning) return

        downloaderJob =
            scope.launch {
                val activeDownloadsFlow =
                    combine(
                        queue.state,
                        preferences.numberOfConcurrentSourceDownloads().asFlow(),
                    ) { queued, parallelCount -> queued to parallelCount }
                        .transformLatest { (queued, parallelCount) ->
                            while (true) {
                                val activeDownloads =
                                    queued
                                        .asSequence()
                                        .filter { it.status <= Download.State.DOWNLOADING }
                                        .groupBy { it.source }
                                        .toList()
                                        .take(parallelCount)
                                        .map { (_, downloads) -> downloads.first() }
                                emit(activeDownloads)

                                if (activeDownloads.isEmpty()) break
                                // Suspend until one of them errors, then re-pick
                                combine(activeDownloads.map(Download::statusFlow)) { states ->
                                    states.contains(Download.State.ERROR)
                                }.filter { it }
                                    .first()
                            }
                        }.distinctUntilChanged()

                // supervisorScope so one failed chapter doesn't take the rest down with it
                supervisorScope {
                    val downloadJobs = mutableMapOf<Download, Job>()

                    activeDownloadsFlow.collectLatest { activeDownloads ->
                        val toStop = downloadJobs.filterKeys { it !in activeDownloads }
                        toStop.forEach { (download, job) ->
                            job.cancel()
                            downloadJobs.remove(download)
                        }

                        activeDownloads
                            .filter { it !in downloadJobs }
                            .forEach { download -> downloadJobs[download] = launchDownloadJob(download) }
                    }
                }
            }
    }

    private fun CoroutineScope.launchDownloadJob(download: Download) =
        launchIO {
            try {
                downloadChapter(download)
                // NonCancellable as a chapter that finished has to leave the queue even if a pause
                // is cancelling us right now - the status is already DOWNLOADED by this point, so
                // pause's DOWNLOADING sweep won't catch it and it would sit in the queue for good.
                // Main thread as the rest of this class assumes queue changes happen there
                withContext(NonCancellable + Dispatchers.Main) { completeDownload(download) }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                Timber.e(e)
                notifier.onError(e.message)
                stop()
            }
        }

    /**
     * Stops the job that decides what to download, cancelling anything in flight.
     */
    private fun cancelDownloaderJob() {
        downloaderJob?.cancel()
        downloaderJob = null
    }

    /**
     * Creates a download object for every chapter and adds them to the downloads queue.
     *
     * @param manga the manga of the chapters to download.
     * @param chapters the list of chapters to download.
     * @param autoStart whether to start the downloader after enqueing the chapters.
     */
    fun queueChapters(
        manga: Manga,
        chapters: List<Chapter>,
        autoStart: Boolean,
    ) = launchIO {
        if (chapters.isEmpty()) {
            return@launchIO
        }

        val source = sourceManager.get(manga.source) as? HttpSource ?: return@launchIO
        val wasEmpty = queue.isEmpty()
        // Called in background thread, the operation can be slow with SAF.
        val chaptersWithoutDir =
            async {
                chapters
                    // Filter out those already downloaded.
                    .filter { provider.findChapterDir(it, manga, source) == null }
                    // Add chapters to queue from the start.
                    .sortedByDescending { it.source_order }
            }

        // Runs in main thread (synchronization needed).
        val chaptersToQueue =
            chaptersWithoutDir
                .await()
                // Filter out those already enqueued.
                .filter { chapter -> queue.none { it.chapter.id == chapter.id } }
                // Create a download for each one.
                .map { Download(source, manga, it) }

        if (chaptersToQueue.isNotEmpty()) {
            // Adding to the queue is enough - a running job re-picks off its state
            queue.addAll(chaptersToQueue)

            // Start downloader if needed
            if (autoStart && wasEmpty) {
                val queuedDownloads = queue.count { it.source !is UnmeteredSource }
                val maxDownloadsFromSource =
                    queue
                        .groupBy { it.source }
                        .filterKeys { it !is UnmeteredSource }
                        .maxOfOrNull { it.value.size } ?: 0
                if (
                    queuedDownloads > DOWNLOADS_QUEUED_WARNING_THRESHOLD ||
                    maxDownloadsFromSource > CHAPTERS_PER_SOURCE_QUEUE_WARNING_THRESHOLD
                ) {
                    withUIContext {
                        notifier.massDownloadWarning()
                    }
                }
                DownloadJob.start(context)
            } else if (!isRunning && !LibraryUpdateJob.isRunning(context)) {
                notifier.onDownloadPaused()
            }
        }
    }

    /**
     * Downloads a chapter.
     *
     * Must leave [download] in either DOWNLOADED or ERROR on every path out. Anything at or below
     * DOWNLOADING still counts as active to [launchDownloaderJob], so returning in one of those
     * states stalls that source for good - nothing would remove it from the queue or signal it.
     *
     * @param download the chapter to be downloaded.
     */
    private suspend fun downloadChapter(download: Download) {
        val chapName = download.chapter.preferredChapterName(context, download.manga, preferences)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            !Environment.isExternalStorageManager()
        ) {
            val intent =
                Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    "package:${context.packageName}".toUri(),
                )

            download.status = Download.State.ERROR
            notifier.onError(
                context.getString(R.string.external_storage_download_notice),
                chapName,
                download.manga.title,
                intent,
            )
            return
        }
        val mangaDir = try {
            provider.getMangaDir(download.manga, download.source)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            Timber.e(error)
            download.status = Download.State.ERROR
            notifier.onError(context.getString(R.string.invalid_download_location), chapName, download.manga.title)
            return
        }

        val availSpace = DiskUtil.getAvailableStorageSpace(mangaDir)
        if (availSpace != -1L && availSpace < MIN_DISK_SPACE) {
            download.status = Download.State.ERROR
            notifier.onError(context.getString(R.string.couldnt_download_low_space), chapName)
            return
        }
        val chapterDirname = provider.getChapterDirName(download.chapter)
        val tmpDir = try {
            mangaDir.createDirectory(chapterDirname + TMP_DIR_SUFFIX)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            Timber.e(error)
            download.status = Download.State.ERROR
            notifier.onError(context.getString(R.string.invalid_download_location), chapName, download.manga.title)
            return
        }

        try {
            // If the page list already exists, start from the file
            val pageList =
                download.pages ?: run {
                    // Otherwise, pull page list from network and add them to download object
                    val pages = download.source.getPageList(download.chapter)

                    if (pages.isEmpty()) {
                        throw Exception(context.getString(R.string.no_pages_found))
                    }
                    // Don't trust index from source
                    val reIndexedPages =
                        pages.mapIndexed { index, page ->
                            Page(
                                index,
                                page.url,
                                page.imageUrl,
                                page.uri,
                            )
                        }
                    download.pages = reIndexedPages
                    reIndexedPages
                }

            // Delete all temporary (unfinished) files
            tmpDir
                .listFiles()
                ?.filter { it.name!!.endsWith(".tmp") }
                ?.forEach { it.delete() }

            download.status = Download.State.DOWNLOADING

            // Get all the URLs to the source images, fetch pages if necessary
            pageList.filter { it.imageUrl.isNullOrEmpty() }.forEach { page ->
                page.status = Page.State.LOAD_PAGE
                try {
                    page.imageUrl = download.source.getImageUrl(page)
                } catch (e: Throwable) {
                    page.status = Page.State.ERROR
                }
            }

            // Start downloading images, consider we can have downloaded images already
            pageList
                .asFlow()
                .flatMapMerge(concurrency = preferences.numberOfConcurrentPageDownloads().get()) { page ->
                    flow {
                        withIOContext { getOrDownloadImage(page, download, tmpDir) }
                        emit(page)
                    }.flowOn(Dispatchers.IO)
                }.collect {
                    // Do when page is downloaded.
                    notifier.onProgressChange(download)
                }

            // Do after download completes
            ensureSuccessfulDownload(download, mangaDir, tmpDir, chapterDirname)
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            // If the page list threw, it will resume here
            Timber.e(error)
            download.status = Download.State.ERROR
            notifier.onError(error.message, chapName, download.manga.title)
        }
    }

    /**
     * Returns the observable which gets the image from the filesystem if it exists or downloads it
     * otherwise.
     *
     * @param page the page to download.
     * @param download the download of the page.
     * @param tmpDir the temporary directory of the download.
     */
    private suspend fun getOrDownloadImage(
        page: Page,
        download: Download,
        tmpDir: UniFile,
    ) {
        // Missing primary-source image URLs are also eligible for a safe fallback.
        val digitCount = (download.pages?.size ?: 0).toString().length.coerceAtLeast(3)
        val filename = String.format("%0${digitCount}d", page.number)
        val tmpFile = tmpDir.findFile("$filename.tmp")

        // Delete temp file if it exists
        tmpFile?.delete()

        // A source can serve HTML, an error page, or an empty response with HTTP 200.
        // Reuse local files only when their bytes actually identify a supported image.
        val existingFile = tmpDir.listFiles()?.find {
            it.name!!.startsWith("$filename.") || it.name!!.startsWith("${filename}__001")
        }
        val imageFile = existingFile?.takeIf(::isValidImageFile)
        if (existingFile != null && imageFile == null) existingFile.delete()

        val chapName = download.chapter.preferredChapterName(context, download.manga, preferences)
        try {
            // If the image is already downloaded, do nothing. Otherwise download from network
            if (page.imageUrl.isNullOrBlank() && imageFile == null) {
                throw IOException("Source did not supply image URL for page " + page.number)
            }
            val file =
                when {
                    imageFile != null -> imageFile
                    chapterCache.isImageInCache(page.imageUrl!!) &&
                        isValidCachedImage(page.imageUrl!!) ->
                        moveImageFromCache(
                            chapterCache.getImageFile(page.imageUrl!!),
                            tmpDir,
                            filename,
                        )
                    else -> downloadImage(page, download.source, tmpDir, filename)
                }

            // When the page is ready, set page path, progress (just in case) and status
            val success = splitTallImageIfNeeded(page, tmpDir)
            if (!success) {
                notifier.onError(
                    context.getString(R.string.download_notifier_split_failed),
                    chapName,
                    download.manga.title,
                )
            }
            page.uri = file.uri
            page.progress = 100
            page.status = Page.State.READY
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            // The source may return a broken image despite reporting HTTP 200.
            // Borrow only this page from an exact edition/issue/page-count match.
            val fallback = try {
                InkShelf2AlternativePages.recover(
                    download.manga, download.chapter, page.index, download.pages?.size ?: 0,
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            }
            if (fallback != null) {
                try {
                    val extension = ImageUtil.findImageType { fallback.bytes.inputStream() }
                        ?: throw IOException("Alternative image is invalid")
                    val saved = tmpDir.createFile("$filename.tmp")
                    saved.openOutputStream().use { it.write(fallback.bytes) }
                    saved.renameTo("$filename.${extension.extension}")
                    page.uri = saved.uri
                    page.progress = 100
                    page.status = Page.State.READY
                    Timber.i("InkShelf image fallback: %s page %s via %s",
                        download.manga.title, page.number, fallback.sourceName)
                    return
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    // The download remains retryable if even fallback storage fails.
                }
            }
            page.progress = 0
            page.status = Page.State.ERROR
            notifier.onError(e.message, chapName, download.manga.title)
        }
    }

    /**
     * Downloads the image from network to a file in tmpDir.
     *
     * @param page the page to download.
     * @param source the source of the page.
     * @param tmpDir the temporary directory of the download.
     * @param filename the filename of the image.
     */
    private suspend fun downloadImage(
        page: Page,
        source: HttpSource,
        tmpDir: UniFile,
        filename: String,
    ): UniFile {
        page.status = Page.State.DOWNLOAD_IMAGE
        page.progress = 0
        return flow {
            val response = source.getImage(page)
            val file = tmpDir.createFile("$filename.tmp")
            try {
                response.body.source().saveTo(file.openOutputStream())
                val imageType = ImageUtil.findImageType { file.openInputStream() }
                    ?: throw IOException("Invalid image data for page ${page.index + 1}; source returned a non-image response")
                if (file.length() <= 0L) throw IOException("Empty image on page ${page.index + 1}")
                file.renameTo("$filename.${imageType.extension}")
            } catch (e: Exception) {
                response.close()
                file.delete()
                throw e
            }
            emit(file)
        }
            // Retry 3 times, waiting 2, 4 and 8 seconds between attempts.
            .retryWhen { _, attempt ->
                if (attempt < 3) {
                    delay((2L shl attempt.toInt()).seconds)
                    true
                } else {
                    false
                }
            }.first()
    }

    /**
     * Copies the image from cache to file in tmpDir.
     *
     * @param cacheFile the file from cache.
     * @param tmpDir the temporary directory of the download.
     * @param filename the filename of the image.
     */
    private fun moveImageFromCache(
        cacheFile: File,
        tmpDir: UniFile,
        filename: String,
    ): UniFile {
        val tmpFile = tmpDir.createFile("$filename.tmp")
        cacheFile.inputStream().use { input ->
            tmpFile.openOutputStream().use { output ->
                input.copyTo(output)
            }
        }
        val extension = ImageUtil.findImageType { cacheFile.inputStream() }
            ?: throw IOException("Cached response is not an image")
        tmpFile.renameTo("$filename.${extension.extension}")
        cacheFile.delete()
        return tmpFile
    }

    /** Read only an image's header, not the entire page, when validating downloads. */
    private fun isValidImageFile(file: UniFile): Boolean =
        runCatching {
            file.length() > 0L && ImageUtil.findImageType { file.openInputStream() } != null
        }.getOrDefault(false)

    private fun isValidCachedImage(url: String): Boolean =
        runCatching {
            val file = chapterCache.getImageFile(url)
            file.length() > 0L && ImageUtil.findImageType { file.inputStream() } != null
        }.getOrDefault(false)

    private fun splitTallImageIfNeeded(
        page: Page,
        tmpDir: UniFile,
    ): Boolean {
        if (!preferences.splitTallImages().get()) return true

        val filename = String.format("%03d", page.number)
        val imageFile =
            tmpDir.listFiles()?.find { it.name!!.startsWith(filename) }
                ?: throw Error(context.getString(R.string.download_notifier_split_page_not_found, page.number))
        val imageFilePath =
            imageFile.filePath
                ?: throw Error(context.getString(R.string.download_notifier_split_page_not_found, page.number))

        // check if the original page was previously split before then skip.
        if (imageFile.name!!.contains("__")) return true

        return try {
            ImageUtil.splitTallImage(imageFile, imageFilePath)
        } catch (e: Exception) {
            Timber.e(e)
            false
        }
    }

    /**
     * Checks if the download was successful.
     *
     * @param download the download to check.
     * @param mangaDir the manga directory of the download.
     * @param tmpDir the directory where the download is currently stored.
     * @param dirname the real (non temporary) directory name of the download.
     */
    private fun ensureSuccessfulDownload(
        download: Download,
        mangaDir: UniFile,
        tmpDir: UniFile,
        dirname: String,
    ) {
        // A partially failed chapter must never remain in DOWNLOADING or be
        // presented as complete. Keep it in the queue with ERROR for retry.
        val downloadPageCount = download.pages?.size
        if (downloadPageCount == null || download.downloadedImages < downloadPageCount) {
            download.status = Download.State.ERROR
            return
        }
        // Ensure that the chapter folder has all the pages
        val downloadedImagesCount =
            tmpDir.listFiles().orEmpty().count {
                val fileName = it.name.orEmpty()
                when {
                    fileName in listOf(/*COMIC_INFO_FILE, */NOMEDIA_FILE) -> false
                    fileName.endsWith(".tmp") -> false
                    // Only count the first split page and not the others
                    fileName.contains("__") && !fileName.endsWith("__001.jpg") -> false
                    else -> true
                }
            }

        // Matching file counts alone are not proof of a good download. In
        // particular, challenge/error HTML can be saved under a .jpg extension.
        val validImages = tmpDir.listFiles().orEmpty()
            .filter { file ->
                val name = file.name.orEmpty()
                name !in listOf(NOMEDIA_FILE) && !name.endsWith(".tmp") &&
                    (!name.contains("__") || name.endsWith("__001.jpg"))
            }.all(::isValidImageFile)

        download.status =
            if (downloadedImagesCount == downloadPageCount && validImages &&
                download.pages.orEmpty().all { it.status == Page.State.READY }
            ) {
                // TODO: Uncomment when #8537 is resolved
//            val chapterUrl = download.source.getChapterUrl(download.chapter)
//            createComicInfoFile(
//                tmpDir,
//                download.manga,
//                download.chapter.toDomainChapter()!!,
//                chapterUrl,
//            )

                // Only rename the directory if it's downloaded
                if (preferences.saveChaptersAsCBZ().get()) {
                    archiveChapter(mangaDir, dirname, tmpDir)
                } else {
                    tmpDir.renameTo(dirname)
                }
                cache.addChapter(dirname, download.manga)

                DiskUtil.createNoMediaFile(tmpDir, context)

                Download.State.DOWNLOADED
            } else {
                Download.State.ERROR
            }
        if (ArcAchievementShelf.enabled && download.status == Download.State.DOWNLOADED) {
            // Only an actual committed folder/CBZ is eligible, not a queue or temporary file.
            runCatching {
                if (provider.findChapterDir(download.chapter, download.manga, download.source) != null) {
                    ArcAchievementShelf.recordSignal(context, ArcCollectibleCover.OFFLINE)
                }
            }.onFailure { Timber.w(it, "Could not record download achievement") }
        }
    }

    /**
     * Archive the chapter pages as a CBZ.
     */
    private fun archiveChapter(
        mangaDir: UniFile,
        dirname: String,
        tmpDir: UniFile,
    ) {
        val zip = mangaDir.createFile("$dirname.cbz$TMP_DIR_SUFFIX")
        ZipOutputStream(BufferedOutputStream(zip.openOutputStream())).use { zipOut ->
            zipOut.setMethod(ZipEntry.STORED)

            tmpDir.listFiles()?.forEach { img ->
                img.openInputStream().use { input ->
                    val data = input.readBytes()
                    val size = img.length()
                    val entry =
                        ZipEntry(img.name).apply {
                            val crc =
                                CRC32().apply {
                                    update(data)
                                }
                            setCrc(crc.value)

                            compressedSize = size
                            setSize(size)
                        }
                    zipOut.putNextEntry(entry)
                    zipOut.write(data)
                }
            }
        }
        zip.renameTo("$dirname.cbz")
        tmpDir.delete()
    }

//    /**
//     * Creates a ComicInfo.xml file inside the given directory.
//     *
//     * @param dir the directory in which the ComicInfo file will be generated.
//     * @param manga the manga.
//     * @param chapter the chapter.
//     * @param chapterUrl the resolved URL for the chapter.
//     */
//    private fun createComicInfoFile(
//        dir: UniFile,
//        manga: Manga,
//        chapter: Chapter,
//        chapterUrl: String,
//    ) {
//        val comicInfo = getComicInfo(manga, chapter, chapterUrl)
//        val comicInfoString = xml.encodeToString(ComicInfo.serializer(), comicInfo)
//        // Remove the old file
//        dir.findFile(COMIC_INFO_FILE)?.delete()
//        dir.createFile(COMIC_INFO_FILE).openOutputStream().use {
//            it.write(comicInfoString.toByteArray())
//        }
//    }

    /**
     * Completes a download. This method is called in the main thread.
     */
    private fun completeDownload(download: Download) {
        // Delete successful downloads from queue
        if (download.status == Download.State.DOWNLOADED) {
            // Remove downloaded chapter from queue
            queue.remove(download)
        }
        if (areAllDownloadsFinished()) {
            stop()
        }
    }

    /**
     * Returns true if all the queued downloads are in DOWNLOADED or ERROR state.
     */
    private fun areAllDownloadsFinished(): Boolean = queue.none { it.status <= Download.State.DOWNLOADING }

    companion object {
        const val TMP_DIR_SUFFIX = "_tmp"
        const val CHAPTERS_PER_SOURCE_QUEUE_WARNING_THRESHOLD = 15
        private const val DOWNLOADS_QUEUED_WARNING_THRESHOLD = 30

        // Arbitrary minimum required space to start a download: 200 MB
        const val MIN_DISK_SPACE = 200 * 1024 * 1024
    }
}
