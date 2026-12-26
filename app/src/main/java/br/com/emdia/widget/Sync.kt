package br.com.emdia.widget

import android.accounts.Account
import android.content.Context
import androidx.work.*
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import java.util.concurrent.TimeUnit
import java.time.LocalDate

const val TASK_SCOPE = "https://www.googleapis.com/auth/tasks"

fun authorization(email: String): AuthorizationRequest = AuthorizationRequest.builder()
    .setAccount(Account(email, "com.google"))
    .setRequestedScopes(listOf(Scope(TASK_SCOPE)))
    .build()

object Sync {
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    fun schedule(context: Context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("refresh", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(network).build())
    }

    fun now(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork("sync", ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(network).build())
    }

    fun stop(context: Context) {
        WorkManager.getInstance(context).apply {
            cancelUniqueWork("sync")
            cancelUniqueWork("refresh")
        }
    }
}

fun reconcile(store: Store, owner: String, api: TasksApi) {
    var rejected = false
    for (todo in store.pending) {
        if (owner != store.session) return
        try {
            store.finish(owner, todo, accepted = api.complete(todo))
        } catch (e: HttpError) {
            // A read-only assignment must not block other completions or future refreshes.
            if (e.code != 400 && !(e.code == 403 && e.reason == "forbidden")) throw e
            store.finish(owner, todo, accepted = false)
            rejected = true
        }
    }
    if (owner == store.session) {
        val choices = store.edits.associate { it.key to it.emoji }
        store.replace(owner, api.load(choices = choices) { todo ->
            owner == store.session && store.pending.none { it.key == todo.key }
        })
        val day = LocalDate.now()
        val rules = store.monthly.filter { it.checked != day }
        if (rules.isNotEmpty() && owner == store.session) {
            try {
                store.recordHistory(owner, rules, api.recentMonthly(rules, day), day)
            } catch (_: java.io.IOException) {
                // Optional history can wait for the next refresh.
            } catch (_: org.json.JSONException) {
                // An incomplete history response must not invalidate open tasks.
            }
        }
        if (rejected) store.fail(owner, "O Google não permitiu concluir uma ou mais tarefas. Confira no Google Tasks.")
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result = synchronized(syncLock) {
        val context = applicationContext
        val store = Store(context)
        val owner = store.session ?: return Result.success()
        val email = store.account ?: return Result.success()
        if (isStopped || owner != store.session) return Result.success()
        val client = Identity.getAuthorizationClient(context)
        try {
            for (attempt in 1..2) {
                val result = Tasks.await(client.authorize(authorization(email)), 30, TimeUnit.SECONDS)
                val token = result.accessToken
                if (result.hasResolution() || token == null || TASK_SCOPE !in result.grantedScopes) {
                    store.fail(owner, "Reconecte sua conta para autorizar o Google Tasks.")
                    return Result.success()
                }
                try {
                    reconcile(store, owner, TasksApi(GoogleHttp(token)))
                    return Result.success()
                } catch (e: HttpError) {
                    if (e.code != 401 || attempt == 2) throw e
                    Tasks.await(client.clearToken(ClearTokenRequest.builder().setToken(token).build()),
                        20, TimeUnit.SECONDS)
                }
            }
            Result.retry()
        } catch (e: Exception) {
            val reason = e.cause ?: e
            val permanent = when {
                reason is HttpError && reason.code == 403 && reason.reason == "accessNotConfigured" ->
                    "Ative a Google Tasks API no projeto do Google Cloud."
                reason is HttpError && reason.code in listOf(400, 401, 403) &&
                    !reason.reason.contains("rateLimit", true) ->
                    "O Google recusou a sincronização. Verifique as permissões e reconecte a conta."
                reason is ApiException && reason.statusCode == 10 ->
                    "Verifique o pacote e o SHA-1 no cliente OAuth Android."
                else -> null
            }
            store.fail(owner, permanent ?: "Não foi possível sincronizar. Vamos tentar de novo.")
            if (permanent == null) Result.retry() else Result.success()
        } finally {
            TodayWidget.render(context)
        }
    }

    companion object {
        private val syncLock = Any()
    }
}
