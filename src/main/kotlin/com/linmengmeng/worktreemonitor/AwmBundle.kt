package com.linmengmeng.worktreemonitor

import com.intellij.DynamicBundle
import org.jetbrains.annotations.Nls
import org.jetbrains.annotations.PropertyKey

/**
 * UI 文案资源包:messages/AwmBundle(默认英文)+ _zh_CN(中文),
 * 经平台 DynamicBundle 跟随 IDE 界面语言,支持语言包动态切换。
 * 放在根包供 ui / domain / service 各层共用;DynamicBundle 构造器为 protected,按平台惯例以子类暴露。
 */
class AwmBundle private constructor() : DynamicBundle(BUNDLE) {

    companion object {
        private const val BUNDLE = "messages.AwmBundle"
        private val INSTANCE = AwmBundle()

        @Nls
        fun message(@PropertyKey(resourceBundle = BUNDLE) key: String, vararg params: Any): String =
            INSTANCE.getMessage(key, *params)
    }
}
