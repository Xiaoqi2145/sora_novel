package com.cyh128.hikari_novel.data.source

import com.cyh128.hikari_novel.data.model.NovelSource
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AccountContext(
    val source: NovelSource,
    val accountId: String,
    val generation: Long
)

/**
 * Marks which account a remote operation belongs to. A response or write is
 * applied only while both the account id and the generation still match.
 */
@Singleton
class AccountContextStore @Inject constructor() {
    private val lock = Any()
    private var generation = 0L
    private val _contexts = MutableStateFlow<Map<NovelSource, AccountContext>>(emptyMap())
    val contexts: StateFlow<Map<NovelSource, AccountContext>> = _contexts.asStateFlow()

    fun snapshot(source: NovelSource): AccountContext? = synchronized(lock) {
        _contexts.value[source]
    }

    fun capture(source: NovelSource, accountId: String?): AccountContext? = synchronized(lock) {
        accountId?.takeIf(String::isNotBlank)?.let { id ->
            _contexts.value[source]
                ?.takeIf { it.accountId == id }
                ?: AccountContext(source, id, generation)
        }
    }

    fun setAccount(source: NovelSource, accountId: String?): AccountContext? = synchronized(lock) {
        generation++
        val next = accountId?.takeIf(String::isNotBlank)?.let {
            AccountContext(source, it, generation)
        }
        _contexts.value = _contexts.value.toMutableMap().apply {
            if (next == null) remove(source) else put(source, next)
        }
        next
    }

    fun invalidate(source: NovelSource): AccountContext? = setAccount(source, null)

    fun isCurrent(context: AccountContext): Boolean = synchronized(lock) {
        _contexts.value[context.source] == context
    }

    fun requireCurrent(context: AccountContext) {
        check(isCurrent(context)) {
            "Remote operation for ${context.source} belongs to a stale account generation"
        }
    }

}
