public class Launcher {
    public static void main(String[] args) throws Exception {
        jade.core.Runtime rt = jade.core.Runtime.instance();
        jade.core.Profile p = new jade.core.ProfileImpl();
        jade.wrapper.AgentContainer c = rt.createMainContainer(p);

        c.createNewAgent("calc1", "CalculatorAgent", null).start();
        c.createNewAgent("calc2", "CalculatorAgent", null).start();
        c.createNewAgent("calc3", "CalculatorAgent", null).start();

        Object[] coordArgs = { "calc1", "calc2", "calc3" };
        c.createNewAgent("coord", "CoordinatorAgent", coordArgs).start();

        c.createNewAgent("client", "ClientAgent", new Object[]{ "coord", 1, 50 }).start();
    }
}
