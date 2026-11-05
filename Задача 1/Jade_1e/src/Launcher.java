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

        container.createNewAgent("calc1", "CalculatorAgent", null).start();
        container.createNewAgent("calc2", "CalculatorAgent", null).start();
        container.createNewAgent("calc3", "CalculatorAgent", null).start();

        container.createNewAgent("coordA", "CoordinatorAgent", null).start();
        container.createNewAgent("coordB", "CoordinatorAgent", null).start();

        container.createNewAgent("custA", "CustomerAgent",
                new Object[] { "coordA,coordB", 3, 1, 200 }).start();
        container.createNewAgent("custB", "CustomerAgent",
                new Object[] { "coordA,coordB", 3, 1, 200 }).start();

        System.out.println("=== Система запущена ===");
    }
}