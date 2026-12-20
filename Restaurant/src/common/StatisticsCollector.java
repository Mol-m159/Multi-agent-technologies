package common;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Сборщик статистики моделирования ресторана.
 * Пассивный singleton: агенты и поведения вызывают его методы
 * в уже существующих точках жизненного цикла (создание заказа,
 * готовность, доставка, уход клиента, отказы, занятость и т.п.).
 * Все величины — в модельных минутах (SimulationClock.nowModelMinutes()).
 */
public final class StatisticsCollector {

    private static final StatisticsCollector INSTANCE = new StatisticsCollector();

    public static StatisticsCollector get() {
        return INSTANCE;
    }

    private StatisticsCollector() {
    }

    /** Количество обслуженных клиентов (заказ доставлен и клиент ушёл). */
    private final AtomicInteger servedClients = new AtomicInteger();

    /** Количество клиентов, покинувших ресторан без обслуживания. */
    private final AtomicInteger unservedClients = new AtomicInteger();

    /** Время ожидания заказа: от создания заказа до доставки (модельные минуты). */
    private final List<Long> orderWaitTimes = new ArrayList<>();

    /** Время приготовления заказа: от принятия координатором до готовности. */
    private final List<Long> orderCookingTimes = new ArrayList<>();

    /** Полное время обслуживания клиента: от получения столика до ухода. */
    private final List<Long> clientServiceTimes = new ArrayList<>();

    /** Максимальная длина очереди задач у координатора. */
    private final AtomicInteger maxCoordinatorTaskQueue = new AtomicInteger();

    /** Максимальная длина очереди входящих сообщений официанта. */
    private final AtomicInteger maxWaiterIncomingQueue = new AtomicInteger();

    /** Максимальная длина очереди заказов координатора. */
    private final AtomicInteger maxCoordinatorOrderQueue = new AtomicInteger();

    /** Максимальная длина очереди PROPOSE/REFUSE координатора. */
    private final AtomicInteger maxCoordinatorProposalQueue = new AtomicInteger();

    /** Максимальная длина очереди TASK_DONE координатора. */
    private final AtomicInteger maxCoordinatorTaskDoneQueue = new AtomicInteger();

    /** Суммарное количество занятых столиков, замеряемое при каждом изменении. */
    private final AtomicLong occupiedTablesSamples = new AtomicLong();
    private final AtomicLong occupiedTablesSum = new AtomicLong();
    private final AtomicInteger maxOccupiedTables = new AtomicInteger();

    /** Количество отказов исполнителей (REFUSE на CFP, REFUSE/FAILURE на TASK_DONE, тайм-ауты PROPOSE). */
    private final AtomicInteger cookRefusals = new AtomicInteger();

    /** Заказы, не завершённые к моменту окончания моделирования. */
    private final Map<String, Long> unfinishedOrders = new ConcurrentHashMap<>();

    /** Загрузка персонала: суммарное время активности по каждому агенту (модельные минуты). */
    private final Map<String, AtomicLong> staffBusyMinutes = new ConcurrentHashMap<>();
    /** Момент начала текущей активности агента (модельные минуты), -1 если свободен. */
    private final Map<String, Long> staffBusyStart = new ConcurrentHashMap<>();

    /** Время получения столика клиентом: clientName -> modelMinutes. */
    private final Map<String, Long> clientSeatedAt = new ConcurrentHashMap<>();

    /** Клиент получил столик. */
    public void onClientSeated(String clientName) {
        clientSeatedAt.put(clientName, SimulationClock.nowModelMinutes());
    }

    /** Клиент покинул ресторан без обслуживания (отказ хостесс или пустой заказ). */
    public void onClientUnserved(String clientName) {
        clientSeatedAt.remove(clientName);
        unservedClients.incrementAndGet();
    }

    /** Заказ создан официантом (метка createdAt уже проставлена). */
    public void onOrderCreated(Order order) {
        unfinishedOrders.put(order.getOrderId(), order.getCreatedAtModelMinutes());
    }

    /** Заказ готов (координатор отправил ORDER_READY). */
    public void onOrderReady(Order order) {
        long now = SimulationClock.nowModelMinutes();
        order.setReadyAtModelMinutes(now);
        long cooking = now - order.getCreatedAtModelMinutes();
        synchronized (orderCookingTimes) {
            orderCookingTimes.add(cooking);
        }
    }

    /** Заказ доставлен клиенту. */
    public void onOrderDelivered(Order order) {
        long now = SimulationClock.nowModelMinutes();
        long wait = now - order.getCreatedAtModelMinutes();
        synchronized (orderWaitTimes) {
            orderWaitTimes.add(wait);
        }
    }

    /** Клиент обслужен и ушёл (заказ завершён). */
    public void onClientServed(Order order) {
        long now = SimulationClock.nowModelMinutes();
        Long seatedAt = clientSeatedAt.remove(order.getClientAgentName());
        if (seatedAt != null) {
            synchronized (clientServiceTimes) {
                clientServiceTimes.add(now - seatedAt);
            }
        }
        servedClients.incrementAndGet();
        unfinishedOrders.remove(order.getOrderId());
    }

    /** Отказ исполнителя (REFUSE на CFP, REFUSE/FAILURE на TASK_DONE, тайм-аут PROPOSE). */
    public void onCookRefusal() {
        cookRefusals.incrementAndGet();
    }

    /** Исполнитель начал работу (reserve / startCooking). */
    public void onStaffBusyStart(String agentName) {
        staffBusyStart.put(agentName, SimulationClock.nowModelMinutes());
        staffBusyMinutes.computeIfAbsent(agentName, k -> new AtomicLong());
    }

    /** Исполнитель освободился (finishCooking / releaseReservation). */
    public void onStaffBusyEnd(String agentName) {
        Long start = staffBusyStart.remove(agentName);
        if (start != null) {
            long delta = SimulationClock.nowModelMinutes() - start;
            staffBusyMinutes.computeIfAbsent(agentName, k -> new AtomicLong())
                    .addAndGet(delta);
        }
    }

    /** Замер длины очереди (вызывается периодически из поведений). */
    public void sampleQueues(int coordTaskQueue, int coordOrderQueue,
                             int coordProposalQueue, int coordTaskDoneQueue,
                             int waiterIncomingQueue) {
        maxCoordinatorTaskQueue.accumulateAndGet(coordTaskQueue, Math::max);
        maxCoordinatorOrderQueue.accumulateAndGet(coordOrderQueue, Math::max);
        maxCoordinatorProposalQueue.accumulateAndGet(coordProposalQueue, Math::max);
        maxCoordinatorTaskDoneQueue.accumulateAndGet(coordTaskDoneQueue, Math::max);
        maxWaiterIncomingQueue.accumulateAndGet(waiterIncomingQueue, Math::max);
    }

    /** Замер количества занятых столиков. */
    public void sampleOccupiedTables(int occupied) {
        occupiedTablesSamples.incrementAndGet();
        occupiedTablesSum.addAndGet(occupied);
        maxOccupiedTables.accumulateAndGet(occupied, Math::max);
    }

    public int getServedClients()   { return servedClients.get(); }
    public int getUnservedClients() { return unservedClients.get(); }


    /** Формирует текстовый отчёт по всем показателям. */
    public String buildReport() {
        StringBuilder sb = new StringBuilder();
        sb.append("\n================ СТАТИСТИКА МОДЕЛИРОВАНИЯ ================\n");

        sb.append(String.format("Обслужено клиентов:                 %d%n", servedClients.get()));
        sb.append(String.format("Покинули без обслуживания:          %d%n", unservedClients.get()));
        sb.append(String.format("Среднее время ожидания заказа:      %.2f модельных мин%n",
                average(orderWaitTimes)));
        sb.append(String.format("Среднее время приготовления заказа: %.2f модельных мин%n",
                average(orderCookingTimes)));
        sb.append(String.format("Среднее полное время обслуживания:  %.2f модельных мин%n",
                average(clientServiceTimes)));

        sb.append("\nЗагрузка персонала (доля активного времени):\n");
        long totalModel = Math.max(1, SimulationClock.nowModelMinutes());
        for (Map.Entry<String, AtomicLong> e : staffBusyMinutes.entrySet()) {
            double ratio = e.getValue().get() / (double) totalModel;
            sb.append(String.format("  %-20s %6.1f%%  (%.1f модельных мин)%n",
                    e.getKey(), ratio * 100.0, (double) e.getValue().get()));
        }

        sb.append(String.format("Макс. длина очереди задач координатора:  %d%n",
                maxCoordinatorTaskQueue.get()));
        sb.append(String.format("Макс. длина очереди заказов координатора: %d%n",
                maxCoordinatorOrderQueue.get()));
        sb.append(String.format("Макс. длина очереди PROPOSE/REFUSE:       %d%n",
                maxCoordinatorProposalQueue.get()));
        sb.append(String.format("Макс. длина очереди TASK_DONE:            %d%n",
                maxCoordinatorTaskDoneQueue.get()));
        sb.append(String.format("Макс. длина очереди входящих официанта:   %d%n",
                maxWaiterIncomingQueue.get()));

        long samples = occupiedTablesSamples.get();
        double avgOccupied = samples == 0 ? 0.0
                : occupiedTablesSum.get() / (double) samples;
        sb.append(String.format("Среднее кол-во занятых столиков:  %.2f (из %d)%n",
                avgOccupied, RestaurantConstants.HALL_CAPACITY));
        sb.append(String.format("Макс. кол-во занятых столиков:    %d%n",
                maxOccupiedTables.get()));

        sb.append(String.format("Отказов исполнителей:              %d%n", cookRefusals.get()));
        sb.append(String.format("Незавершённых заказов на конец:    %d%n",
                unfinishedOrders.size()));

        sb.append("===========================================================\n");
        return sb.toString();
    }

    public int getUnfinishedOrderCount() {
        return unfinishedOrders.size();
    }

    private static double average(List<Long> values) {
        synchronized (values) {
            if (values.isEmpty()) return 0.0;
            long sum = 0;
            for (Long v : values) sum += v;
            return sum / (double) values.size();
        }
    }

    /** Сброс перед новым запуском (если нужно). */
    public void reset() {
        servedClients.set(0);
        unservedClients.set(0);
        synchronized (orderWaitTimes) { orderWaitTimes.clear(); }
        synchronized (orderCookingTimes) { orderCookingTimes.clear(); }
        synchronized (clientServiceTimes) { clientServiceTimes.clear(); }
        maxCoordinatorTaskQueue.set(0);
        maxWaiterIncomingQueue.set(0);
        maxCoordinatorOrderQueue.set(0);
        maxCoordinatorProposalQueue.set(0);
        maxCoordinatorTaskDoneQueue.set(0);
        occupiedTablesSamples.set(0);
        occupiedTablesSum.set(0);
        maxOccupiedTables.set(0);
        cookRefusals.set(0);
        unfinishedOrders.clear();
        staffBusyMinutes.clear();
        staffBusyStart.clear();
        clientSeatedAt.clear();
    }
}