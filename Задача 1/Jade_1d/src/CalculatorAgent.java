import jade.core.Agent;
import jade.core.behaviours.Behaviour;
import jade.core.behaviours.FSMBehaviour;
import jade.core.behaviours.OneShotBehaviour;
import jade.core.behaviours.ThreadedBehaviourFactory;
import jade.domain.DFService;
import jade.domain.FIPAException;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

public class CalculatorAgent extends Agent {

    public static final String SERVICE_TYPE = "sum-calculator";
    public static final String SERVICE_NAME = "sum";

    public static final String ST_WAIT = "WAITING";
    public static final String ST_COMP = "COMPUTING";

    private final ThreadedBehaviourFactory tbf = new ThreadedBehaviourFactory();

    public static class SharedState {
        ACLMessage pending;
    }

    @Override
    protected void setup() {
        System.out.println("Вычислитель " + getLocalName() + " запущен");

        DFAgentDescription dfd = new DFAgentDescription();
        dfd.setName(getAID());
        ServiceDescription sd = new ServiceDescription();
        sd.setType(SERVICE_TYPE);
        sd.setName(SERVICE_NAME);
        dfd.addServices(sd);
        try { DFService.register(this, dfd); }
        catch (FIPAException e) { e.printStackTrace(); doDelete(); return; }

        SharedState shared = new SharedState();
        FSMBehaviour fsm = new FSMBehaviour(this);

        fsm.registerFirstState(new WaitingState(this, shared), ST_WAIT);
        fsm.registerState     (new ComputingState(this, shared), ST_COMP);

        fsm.registerTransition(ST_WAIT, ST_COMP, 0);
        fsm.registerTransition(ST_COMP, ST_WAIT, 0);

        addBehaviour(fsm);
    }

    @Override
    protected void takeDown() {
        try { tbf.interrupt(); } catch (Exception ignored) { }
        try { DFService.deregister(this); }
        catch (FIPAException e) { e.printStackTrace(); }
        System.out.println(getLocalName() + ": остановлен");
    }

    ThreadedBehaviourFactory getThreadedBehaviourFactory() { return tbf; }


    private static class WaitingState extends Behaviour {
        private final CalculatorAgent agent;
        private final SharedState shared;
        private boolean finished = false;

        WaitingState(CalculatorAgent a, SharedState s) { agent = a; shared = s; }

        @Override
        public void action() {
            MessageTemplate mt = MessageTemplate.and(
                    MessageTemplate.MatchPerformative(ACLMessage.REQUEST),
                    MessageTemplate.MatchLanguage("sum"));
            ACLMessage msg = agent.receive(mt);
            if (msg == null) { block(); return; }

            shared.pending = msg;
            System.out.println(agent.getLocalName() +
                    ": принял REQUEST '" + msg.getContent() +
                    "' от " + msg.getSender().getLocalName() + " -> COMPUTING");
            finished = true;
        }

        @Override public boolean done() { return finished; }
        @Override public void reset() { finished = false; super.reset(); }
    }

    private static class ComputingState extends Behaviour {
        private final CalculatorAgent agent;
        private final SharedState shared;
        private boolean finished = false;

        ComputingState(CalculatorAgent a, SharedState s) { agent = a; shared = s; }

        @Override
        public void action() {
            if (shared.pending == null) { finished = true; return; }

            ACLMessage req = shared.pending;
            shared.pending = null;

            Behaviour task = new ComputeTask(agent, req);

            Behaviour threaded = agent.getThreadedBehaviourFactory().wrap(task);
            agent.addBehaviour(threaded);

            System.out.println(agent.getLocalName() +
                    ": запустил вычисление в отдельном потоке для " +
                    req.getSender().getLocalName() +
                    " (conv=" + req.getConversationId() + ")");

            finished = true;
        }

        @Override public boolean done() { return finished; }
        @Override public void reset() { finished = false; super.reset(); }
    }

    private static class ComputeTask extends OneShotBehaviour {
        private final CalculatorAgent agent;
        private final ACLMessage request;

        ComputeTask(CalculatorAgent a, ACLMessage request) {
            this.agent = a;
            this.request = request;
        }

        @Override
        public void action() {
            String threadName = Thread.currentThread().getName();
            try {
                String[] parts = request.getContent().split(",");
                int a = Integer.parseInt(parts[0].trim());
                int b = Integer.parseInt(parts[1].trim());

                long sum = 0;
                for (int i = a; i <= b; i++) sum += i;

                Thread.sleep(500);

                ACLMessage reply = request.createReply();
                reply.setPerformative(ACLMessage.CONFIRM);
                reply.setLanguage("sum");
                reply.setContent(String.valueOf(sum));
                agent.send(reply);

                System.out.println(agent.getLocalName() +
                        " [" + threadName + "]: посчитал [" + a + ".." + b +
                        "] = " + sum + " -> CONFIRM для " +
                        request.getSender().getLocalName() +
                        " (conv=" + request.getConversationId() + ")");
            } catch (Exception e) {
                ACLMessage reply = request.createReply();
                reply.setPerformative(ACLMessage.FAILURE);
                reply.setContent("Ошибка вычисления: " + e.getMessage());
                agent.send(reply);
                System.out.println(agent.getLocalName() +
                        " [" + threadName + "]: ОШИБКА: " + e.getMessage());
            }
        }
    }
}