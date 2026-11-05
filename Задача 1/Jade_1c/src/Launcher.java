import jade.core.Profile;
import jade.core.ProfileImpl;
import jade.core.Runtime;
import jade.wrapper.AgentContainer;

public class Launcher {

    public static void main(String[] args) throws Exception {
        Runtime rt = Runtime.instance();
        Profile p = new ProfileImpl();
        p.setParameter(Profile.GUI, "true");
        AgentContainer container = rt.createMainContainer(p);

        // --- 3 вычислителя ---
        container.createNewAgent("calc1", "CalculatorAgent", null).start();
        container.createNewAgent("calc2", "CalculatorAgent", null).start();
        container.createNewAgent("calc3", "CalculatorAgent", null).start();

        // --- координатор---
        container.createNewAgent("coord", "CoordinatorAgent", null).start();

        // --- клиент-нагрузчик ---
        // REQUEST #1: 1..100  (координатор сразу уйдёт в COMPUTING)
        // REQUEST #2: 1..100  (прилетит в окно COMPUTING → ожидаем REFUSE)
        Object[] stressArgs = new Object[] { "coord", 1, 100, 1, 100 };
        container.createNewAgent("stress", "ClientAgent", stressArgs).start();

        System.out.println("=== Система запущена. Ожидаем в логах REFUSE на REQUEST #2 ===");
    }
}