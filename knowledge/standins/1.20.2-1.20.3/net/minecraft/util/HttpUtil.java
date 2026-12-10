package mmt.standin.net.minecraft.util;

import com.google.common.util.concurrent.ListeningExecutorService;
import com.google.common.util.concurrent.MoreExecutors;
import net.minecraft.Util;

/**
 * 1.20.2's HttpUtil.DOWNLOAD_EXECUTOR was a listening wrapper around its download thread pool. In 1.20.3 the download
 * queue uses Util.nonCriticalIoPool(), so expose that same pool through the old listening interface. Fabric's 1.20.3
 * update post does not cover the executor.
 */
public final class HttpUtil {

    private static final ListeningExecutorService DOWNLOADS = MoreExecutors.listeningDecorator(Util.nonCriticalIoPool());

    private HttpUtil() {}

    public static ListeningExecutorService DOWNLOAD_EXECUTOR() {
        return DOWNLOADS;
    }
}
