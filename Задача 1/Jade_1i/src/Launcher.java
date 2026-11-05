import jade.core.Location;
import jade.core.Profile;
import jade.core.ProfileImpl;
import jade.core.Runtime;
import jade.wrapper.AgentContainer;

public class Launcher {

    public static void main(String[] args) throws Exception {
        Runtime rt = Runtime.instance();

        Profile mainProfile = new ProfileImpl();
        mainProfile.setParameter(Profile.GUI, "true");
        mainProfile.setParameter(Profile.PLATFORM_ID, "sum-platform");
        AgentContainer mainContainer = rt.createMainContainer(mainProfile);
        System.out.println("=== Main Container запущен ===");
        Thread.sleep(1500);

        Profile periph = new ProfileImpl();
        periph.setParameter(Profile.MAIN_HOST, "localhost");
        periph.setParameter(Profile.MAIN_PORT, "1099");
        periph.setParameter(Profile.CONTAINER_NAME, "agents-container");
        AgentContainer agentsContainer = rt.createAgentContainer(periph);
        System.out.println("=== Peripheral Container подключён ===");

        agentsContainer.createNewAgent("probe", "ContainerProbeAgent", null).start();
        Thread.sleep(1500);

        Location dest = ContainerProbeAgent.containerLocation;
        if (dest == null) {
            System.err.println("=== НЕ УДАЛОСЬ получить Location контейнера ===");
            return;
        }
        System.out.println("=== Destination Location = " + dest + " ===");

        Object[] calcArgs = new Object[] { dest };
        mainContainer.createNewAgent("calc1", "CalculatorAgent", calcArgs).start();
        mainContainer.createNewAgent("calc2", "CalculatorAgent", calcArgs).start();
        mainContainer.createNewAgent("calc3", "CalculatorAgent", calcArgs).start();

        Object[] custArgs = new Object[] { 2, 1, 200, dest };
        mainContainer.createNewAgent("custA", "CustomerAgent", custArgs).start();

        Object[] killerArgs = new Object[] { 12_000, dest };
        mainContainer.createNewAgent("killer", "KillerAgent", killerArgs).start();

        new Thread(() -> {
            try { Thread.sleep(15_000); } catch (InterruptedException ignored) {}
            try {
                Object[] custBArgs = new Object[] { 3, 1, 200, dest };
                mainContainer.createNewAgent("custB", "CustomerAgent", custBArgs).start();
            } catch (Exception e) { e.printStackTrace(); }
        }).start();

        System.out.println("=== Агенты запущены в MAIN и мигрируют в PERIPHERAL ===");
    }
}