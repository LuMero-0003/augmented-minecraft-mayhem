package com.mayhem;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

/**
 * 저장하지 않는 서버 상태(쿨다운·마지막 전투 시각 등)를 담는 static 컬렉션. 서버가 멈추면 모두 비운다.
 * 싱글플레이는 게임을 끄지 않고 다른 월드를 열 수 있는데, 새 서버의 tick은 0부터라 앞 월드의 tick이 남아 있으면
 * 그만큼 오랫동안 "전투 중"·"쿨다운 중"이 된다. 서버 상태용 static 컬렉션은 {@code new HashMap<>()} 대신 여기서 만든다.
 */
public final class ServerMemory {
	private static final List<Runnable> RESETS = new CopyOnWriteArrayList<>();

	private ServerMemory() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> RESETS.forEach(Runnable::run));
	}

	/** 서버가 멈춘 뒤 실행할 초기화(컬렉션이 아닌 static 값). */
	public static void onStop(Runnable reset) {
		RESETS.add(reset);
	}

	public static <K, V> Map<K, V> map() {
		Map<K, V> map = new HashMap<>();
		onStop(map::clear);
		return map;
	}

	public static <T> Set<T> set() {
		Set<T> set = new HashSet<>();
		onStop(set::clear);
		return set;
	}

	public static <T> List<T> list() {
		List<T> list = new ArrayList<>();
		onStop(list::clear);
		return list;
	}

	public static <T> Deque<T> deque() {
		Deque<T> deque = new ArrayDeque<>();
		onStop(deque::clear);
		return deque;
	}
}
