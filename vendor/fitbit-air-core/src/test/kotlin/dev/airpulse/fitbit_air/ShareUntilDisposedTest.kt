package dev.airpulse.fitbit_air

import io.reactivex.Single
import io.reactivex.disposables.CompositeDisposable
import io.reactivex.subjects.SingleSubject
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class ShareUntilDisposedTest {
    @Test fun `closing the session cancels the request at once`() {
        var cancelled = 0
        val owner = CompositeDisposable()
        val shared = shareUntilDisposed(Single.never<Int>().doOnDispose { cancelled++ }, owner)
        owner.add(shared.subscribe())
        owner.clear()
        assertEquals(1, cancelled)
    }

    @Test fun `the request runs once and late readers get its result`() {
        var runs = 0
        val source = SingleSubject.create<Int>()
        val shared = shareUntilDisposed(source.doOnSubscribe { runs++ }, CompositeDisposable())
        source.onSuccess(2)
        assertEquals(2, shared.blockingGet()); assertEquals(2, shared.blockingGet())
        assertTrue(runs == 1)
    }
}
