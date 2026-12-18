package dev.follow.music.platform

import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.network.CacheStrategy
import coil3.network.ConcurrentRequestStrategy
import coil3.network.ktor3.KtorNetworkFetcherFactory
import dev.follow.music.net.FollowHttp

/**
 * 配置全局图片加载器，使封面请求也经过统一 HTTP 客户端。
 *
 * 这样图片请求与接口、音频共享同一份日志、限流、重试与超时设置，
 * 不会在运行日志里缺失。Coil 的其余默认组件仍由服务发现补齐。
 * 客户端通过工厂延迟到抓取线程初始化，避免首帧组合时在主线程创建。
 */
@OptIn(ExperimentalCoilApi::class)
fun configureImageLoader() {
    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context)
            .components {
                add(
                    KtorNetworkFetcherFactory(
                        httpClient = { FollowHttp },
                        cacheStrategy = { CacheStrategy.DEFAULT },
                        concurrentRequestStrategy = { ConcurrentRequestStrategy.UNCOORDINATED },
                    ),
                )
            }
            .build()
    }
}
