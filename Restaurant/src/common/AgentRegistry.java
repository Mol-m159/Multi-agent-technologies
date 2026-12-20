package common;

import agents.ClientAgent;
import agents.CookAgent;
import agents.HostessAgent;
import agents.RestaurantCoordinatorAgent;
import agents.WaiterAgent;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Статический реестр агентов.
 * JADE не отдаёт наружу указатель на jade.core.Agent,
 * поэтому агенты сами регистрируются в setup() и снимаются в takeDown().
 */
public final class AgentRegistry {

    private static final Map<String, HostessAgent>              hostesses    = new ConcurrentHashMap<>();
    private static final Map<String, RestaurantCoordinatorAgent> coordinators = new ConcurrentHashMap<>();
    private static final Map<String, WaiterAgent>               waiters      = new ConcurrentHashMap<>();
    private static final Map<String, CookAgent>                 cooks        = new ConcurrentHashMap<>();
    private static final Map<String, ClientAgent>               clients      = new ConcurrentHashMap<>();

    private AgentRegistry() {}

    // --- регистрация ---
    public static void registerHostess(String name, HostessAgent a)              { hostesses.put(name, a); }
    public static void registerCoordinator(String name, RestaurantCoordinatorAgent a) { coordinators.put(name, a); }
    public static void registerWaiter(String name, WaiterAgent a)                { waiters.put(name, a); }
    public static void registerCook(String name, CookAgent a)                    { cooks.put(name, a); }
    public static void registerClient(String name, ClientAgent a)                { clients.put(name, a); }

    // --- дерегистрация ---
    public static void unregisterHostess(String name)     { hostesses.remove(name); }
    public static void unregisterCoordinator(String name) { coordinators.remove(name); }
    public static void unregisterWaiter(String name)      { waiters.remove(name); }
    public static void unregisterCook(String name)        { cooks.remove(name); }
    public static void unregisterClient(String name)      { clients.remove(name); }

    // --- доступ ---
    public static HostessAgent               getHostess(String name)     { return hostesses.get(name); }
    public static RestaurantCoordinatorAgent getCoordinator(String name) { return coordinators.get(name); }
    public static Map<String, WaiterAgent> getAllWaiters() {
        return Collections.unmodifiableMap(waiters);
    }
    public static Map<String, CookAgent> getAllCooks() {
        return Collections.unmodifiableMap(cooks);
    }
    public static Map<String, ClientAgent> getAllClients() {
        return Collections.unmodifiableMap(clients);
    }
    public static int                        getClientCount()            { return clients.size(); }

    public static void clear() {
        hostesses.clear();
        coordinators.clear();
        waiters.clear();
        cooks.clear();
        clients.clear();
    }
}