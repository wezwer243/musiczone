package com.gradientnick.musiczone.client.audio;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 생산자(lavaplayer 스레드) → 소비자(MC 사운드 스레드) 링 버퍼.
 * write는 공간이 날 때까지 대기(타임아웃 있음), read는 절대 대기하지 않는다.
 */
public final class PcmRingBuffer implements PcmSource {
    private final byte[] data;
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition notFull = lock.newCondition();
    private int readPos;
    private int writePos;
    private int size;
    /** 지금까지 소비자가 읽어 간 총 바이트. 재생 위치 계산용. */
    private long totalRead;
    private volatile boolean ended;
    private volatile boolean closed;

    public PcmRingBuffer(int capacityBytes) {
        this.data = new byte[capacityBytes];
    }

    public int capacity() {
        return data.length;
    }

    /** len 바이트를 모두 쓸 때까지 대기. 타임아웃·닫힘 시 false. */
    public boolean write(byte[] src, int off, int len, long timeoutMs) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        lock.lockInterruptibly();
        try {
            while (len > 0) {
                if (closed) return false;
                int free = data.length - size;
                if (free == 0) {
                    long remaining = deadline - System.nanoTime();
                    if (remaining <= 0) return false;
                    notFull.awaitNanos(remaining);
                    continue;
                }
                int n = Math.min(len, free);
                int first = Math.min(n, data.length - writePos);
                System.arraycopy(src, off, data, writePos, first);
                int second = n - first;
                if (second > 0) System.arraycopy(src, off + first, data, 0, second);
                writePos = (writePos + n) % data.length;
                size += n;
                off += n;
                len -= n;
            }
            return true;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public int read(byte[] dst, int off, int len) {
        lock.lock();
        try {
            int n = Math.min(len, size);
            if (n == 0) return 0;
            int first = Math.min(n, data.length - readPos);
            System.arraycopy(data, readPos, dst, off, first);
            int second = n - first;
            if (second > 0) System.arraycopy(data, 0, dst, off + first, second);
            readPos = (readPos + n) % data.length;
            size -= n;
            totalRead += n;
            notFull.signalAll();
            return n;
        } finally {
            lock.unlock();
        }
    }

    /** 소비자가 읽어 간 총 바이트 수 (사운드 엔진 큐에 들어간 양, 실제 스피커 출력보다 최대 약 1초 앞섬). */
    public long totalReadBytes() {
        lock.lock();
        try {
            return totalRead;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public int available() {
        lock.lock();
        try {
            return size;
        } finally {
            lock.unlock();
        }
    }

    public void clear() {
        lock.lock();
        try {
            readPos = writePos = size = 0;
            ended = false;
            notFull.signalAll();
        } finally {
            lock.unlock();
        }
    }

    /** 생산자가 트랙 끝에 도달했음을 표시. 남은 데이터는 계속 읽힌다. */
    public void markEnded() {
        ended = true;
    }

    @Override
    public boolean isEnded() {
        return ended;
    }

    public boolean isClosed() {
        return closed;
    }

    @Override
    public void close() {
        lock.lock();
        try {
            closed = true;
            ended = true;
            notFull.signalAll();
        } finally {
            lock.unlock();
        }
    }
}
