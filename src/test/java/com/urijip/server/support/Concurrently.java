package com.urijip.server.support;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

// 동시 요청을 흉내 내는 테스트 도우미. 작업을 한꺼번에 시작하고, 순서대로 결과나 던진 예외를 모은다.
public final class Concurrently {

	private Concurrently() {
	}

	public static List<Object> run(Callable<?>... tasks) throws InterruptedException {
		CountDownLatch start = new CountDownLatch(1);
		try (ExecutorService executor = Executors.newFixedThreadPool(tasks.length)) {
			List<Future<?>> futures = new ArrayList<>();
			for (Callable<?> task : tasks) {
				futures.add(executor.submit(() -> {
					start.await();
					return task.call();
				}));
			}
			start.countDown();
			List<Object> results = new ArrayList<>();
			for (Future<?> future : futures) {
				try {
					results.add(future.get());
				} catch (ExecutionException e) {
					results.add(e.getCause());
				}
			}
			return results;
		}
	}

}
