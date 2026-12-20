package common;

/**
 * Единые модельные часы для всей симуляции.
 * Соотношение реального и модельного времени:
 *   1 реальная минута = MODEL_MINUTES_PER_REAL_MINUTE модельных минут
 *   (по умолчанию 60, то есть 1 реальная минута = 1 модельный час).
 * Модельное время измеряется в минутах от момента старта модели.
 * Все агенты обращаются к SimulationClock.nowModelMinutes(),
 * чтобы получить согласованное «текущее» модельное время.
 */
public final class SimulationClock {

    private SimulationClock() {
    }

    /** Реальный момент старта модели (System.currentTimeMillis()). */
    private static volatile long startRealMillis = -1L;

    /**
     * Запускает часы. Вызывается один раз в Main перед созданием агентов.
     * Повторный вызов перезапускает отсчёт.
     */
    public static synchronized void start() {
        startRealMillis = System.currentTimeMillis();
    }

    /**
     * Текущее модельное время в минутах от старта.
     * Если часы не запущены — возвращает 0.
     */
    public static long nowModelMinutes() {
        long start = startRealMillis;
        if (start < 0) {
            return 0L;
        }
        long elapsedRealMillis = System.currentTimeMillis() - start;
        return elapsedRealMillis * RestaurantConstants.MODEL_MINUTES_PER_REAL_MINUTE
                / 60_000L;
    }

    /**
     * Переводит модельные минуты в реальные миллисекунды
     */
    public static long modelMinutesToRealMillis(int modelMinutes) {
        return  modelMinutesToRealMillis((long) modelMinutes);
    }

    /** Переводит модельные минуты в реальные миллисекунды (long-версия). */
    public static long modelMinutesToRealMillis(long modelMinutes) {
        return modelMinutes * 60_000L
                / RestaurantConstants.MODEL_MINUTES_PER_REAL_MINUTE;
    }

    /**
     * Сколько реальных миллисекунд прошло с момента старта.
     */
    public static long elapsedRealMillis() {
        long start = startRealMillis;
        return start < 0 ? 0L : System.currentTimeMillis() - start;
    }

    /**
     * Сброс часов.
     */
    public static synchronized void reset() {
        startRealMillis = -1L;
    }

    /** Запущены ли часы. */
    public static boolean isStarted() {
        return startRealMillis >= 0;
    }
}