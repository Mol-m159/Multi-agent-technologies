import agents.*;
import common.AgentRegistry;
import common.RestaurantConstants;
import common.SimulationClock;
import common.StatisticsCollector;
import jade.core.Profile;
import jade.core.ProfileImpl;
import jade.core.Runtime;
import jade.wrapper.AgentController;
import jade.wrapper.ContainerController;
import jade.wrapper.StaleProxyException;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Точка входа в моделирование ресторана.
 * Два контейнера: workers и clients.
 */
public class Main {

    private static final String MAIN_HOST = "localhost";
    private static final int    MAIN_PORT = 1099;

    private static final String WORKERS_CONTAINER = "workers";
    private static final String CLIENTS_CONTAINER = "clients";

    private static final long GENERATION_DURATION_MS =
            RestaurantConstants.RESTAURANT_DURATION * 60_000L;
    private static final long QUIET_CHECK_INTERVAL_MS = 500L;
    private static final long MAX_DRAIN_WAIT_MS = 10 * 60_000L;
    private static final long QUIET_REQUIRED_MS = 5000L;

    /** Сколько клиентов создали — для логов и для проверки «пусто». */
    private static final AtomicInteger clientsCreated = new AtomicInteger(0);

    public static void main(String[] args) throws Exception {
        StatisticsCollector.get().reset();
        AgentRegistry.clear();
        clientsCreated.set(0);
        SimulationClock.start();

        Runtime rt = Runtime.instance();
        rt.setCloseVM(true);

        // --- main-контейнер ---
        Profile mainProfile = new ProfileImpl();
        mainProfile.setParameter(Profile.GUI, "false");
        mainProfile.setParameter(Profile.MAIN_HOST, MAIN_HOST);
        mainProfile.setParameter(Profile.MAIN_PORT, String.valueOf(MAIN_PORT));
        mainProfile.setParameter(Profile.PLATFORM_ID, "restaurant-platform");
        ContainerController mainContainer = rt.createMainContainer(mainProfile);

        // --- контейнер рабочих ---
        Profile workersProfile = new ProfileImpl();
        workersProfile.setParameter(Profile.GUI, "false");
        workersProfile.setParameter(Profile.CONTAINER_NAME, WORKERS_CONTAINER);
        workersProfile.setParameter(Profile.MAIN_HOST, MAIN_HOST);
        workersProfile.setParameter(Profile.MAIN_PORT, String.valueOf(MAIN_PORT));
        ContainerController workersContainer = rt.createAgentContainer(workersProfile);

        // --- контейнер клиентов ---
        Profile clientsProfile = new ProfileImpl();
        clientsProfile.setParameter(Profile.GUI, "false");
        clientsProfile.setParameter(Profile.CONTAINER_NAME, CLIENTS_CONTAINER);
        clientsProfile.setParameter(Profile.MAIN_HOST, MAIN_HOST);
        clientsProfile.setParameter(Profile.MAIN_PORT, String.valueOf(MAIN_PORT));
        ContainerController clientsContainer = rt.createAgentContainer(clientsProfile);

        // --- Рабочие агенты ---
        workersContainer.createNewAgent(
                "hostess", HostessAgent.class.getName(), null).start();
        workersContainer.createNewAgent(
                "coordinator", RestaurantCoordinatorAgent.class.getName(), null).start();

        int waiterCount = RestaurantConstants.getWaiterCount();
        List<AgentController> waiterCtrls = new ArrayList<>();
        for (int i = 1; i <= waiterCount; i++) {
            AgentController c = workersContainer.createNewAgent(
                    "waiter" + i, WaiterAgent.class.getName(), null);
            c.start();
            waiterCtrls.add(c);
        }

        int bartenderCount = RestaurantConstants.getBartenderCount();
        for (int i = 1; i <= bartenderCount; i++) {
            workersContainer.createNewAgent(
                    "bartender" + i, BartenderAgent.class.getName(), null).start();
        }

        int hotCookCount = RestaurantConstants.getHotCookCount();
        for (int i = 1; i <= hotCookCount; i++) {
            workersContainer.createNewAgent(
                    "hotCook" + i, HotKitchenAgent.class.getName(), null).start();
        }

        int coldCookCount = RestaurantConstants.getColdCookCount();
        for (int i = 1; i <= coldCookCount; i++) {
            workersContainer.createNewAgent(
                    "coldCook" + i, ColdKitchenAgent.class.getName(), null).start();
        }

        System.out.println("[Main] рабочие агенты запущены: waiter=" + waiterCount
                + ", bartender=" + bartenderCount
                + ", hotCook=" + hotCookCount
                + ", coldCook=" + coldCookCount);

        Thread.sleep(1000L); // DF устояться

        // --- Генерация клиентов ---
        System.out.println("[Main] старт генерации клиентов на "
                + (GENERATION_DURATION_MS / 1000L) + " с (реальных)");
        long generationEndAt = System.currentTimeMillis() + GENERATION_DURATION_MS;
        generateClients(clientsContainer, generationEndAt);
        System.out.println("[Main] генерация остановлена, создано клиентов: "
                + clientsCreated.get());

        // --- Ожидание завершения обслуживания ---
        System.out.println("[Main] ожидание завершения обслуживания...");
        waitUntilQuiet();

        // --- Остановка ---
        System.out.println("[Main] остановка рабочих агентов...");
        try { workersContainer.kill(); } catch (StaleProxyException ignored) {}

        // --- Отчёт ---
        System.out.println(StatisticsCollector.get().buildReport());

        // --- Остановка платформы ---
        try { clientsContainer.kill(); } catch (StaleProxyException ignored) {}
        try { mainContainer.kill(); }    catch (StaleProxyException ignored) {}
        rt.shutDown();
        System.out.println("[Main] моделирование завершено");
    }

    private static void generateClients(ContainerController clientsContainer,
                                        long generationEndAt) throws Exception {
        double perRealMinute = RestaurantConstants.getClientsPerRealMinute();
        long meanIntervalMs = Math.max(1L, (long) (60_000.0 / perRealMinute));

        while (System.currentTimeMillis() < generationEndAt) {
            double u = ThreadLocalRandom.current().nextDouble();
            long intervalMs = (long) (-Math.log(1.0 - u) * meanIntervalMs);
            if (intervalMs > 0) Thread.sleep(intervalMs);
            if (System.currentTimeMillis() >= generationEndAt) break;

            int idx = clientsCreated.incrementAndGet();
            int visitors = RestaurantConstants.getRandomVisitorCount();
            clientsContainer.createNewAgent(
                    "client" + idx, ClientAgent.class.getName(),
                    new Object[]{visitors}).start();
        }
    }


    private static void waitUntilQuiet() throws Exception {
        long deadline = System.currentTimeMillis() + MAX_DRAIN_WAIT_MS;
        long quietSince = -1L;

        while (System.currentTimeMillis() < deadline) {
            boolean clientsGone = AgentRegistry.getAllClients().isEmpty();
            boolean workersIdle = !isWorkersBusy();

            if (clientsGone && workersIdle) {
                if (quietSince < 0) {
                    quietSince = System.currentTimeMillis();
                    System.out.println("[Main] система пуста, ждём тишины "
                            + (QUIET_REQUIRED_MS / 1000L) + " с...");
                } else if (System.currentTimeMillis() - quietSince >= QUIET_REQUIRED_MS) {
                    System.out.println("[Main] система пуста — завершаем");
                    return;
                }
            } else {
                if (quietSince >= 0) {
                    System.out.println("[Main] система снова активна, сбрасываем таймер тишины");
                    quietSince = -1L;
                }
            }
            Thread.sleep(QUIET_CHECK_INTERVAL_MS);
        }
        System.out.println("[Main] ВНИМАНИЕ: превышено время ожидания 'пусто', "
                + "завершаем принудительно");
    }

    private static boolean isWorkersBusy() {
        if (StatisticsCollector.get().getUnfinishedOrderCount() > 0) {
            return true;
        }

        // Координатор
        RestaurantCoordinatorAgent coordinator =
                AgentRegistry.getCoordinator("coordinator");
        if (coordinator != null) {
            if (!coordinator.getOrders().isEmpty())         return true;
            if (!coordinator.getTaskQueue().isEmpty())      return true;
            if (!coordinator.getOrderQueue().isEmpty())     return true;
            if (!coordinator.getProposalQueue().isEmpty())  return true;
            if (!coordinator.getTaskDoneQueue().isEmpty())  return true;
        }

        HostessAgent hostess = AgentRegistry.getHostess("hostess");
        if (hostess != null && hostess.getOccupiedCount() > 0) {
            return true;
        }

        for (WaiterAgent waiter : AgentRegistry.getAllWaiters().values()) {
            if (waiter == null) continue;
            if (!waiter.getActiveOrders().isEmpty())   return true;
            if (waiter.getCurrentAction() != null)     return true;
            if (!waiter.getIncomingQueue().isEmpty())  return true;
        }

        for (CookAgent cook : AgentRegistry.getAllCooks().values()) {
            if (cook != null && cook.isBusy()) return true;
        }

        return false;
    }
}