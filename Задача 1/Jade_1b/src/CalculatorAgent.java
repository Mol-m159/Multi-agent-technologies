import jade.core.Agent;
import jade.core.AID;
import jade.core.behaviours.CyclicBehaviour;
import jade.domain.DFService;
import jade.domain.FIPAException;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.lang.acl.ACLMessage;

public class CalculatorAgent extends Agent {

    public static final String SERVICE_TYPE = "sum-calculator";
    public static final String SERVICE_NAME = "sum";

    @Override
    protected void setup() {
        System.out.println("Вычислитель " + getAID().getLocalName() + " запущен");

        DFAgentDescription dfd = new DFAgentDescription();
        dfd.setName(getAID());
        ServiceDescription sd = new ServiceDescription();
        sd.setType(SERVICE_TYPE);
        sd.setName(SERVICE_NAME);
        dfd.addServices(sd);
        try {
            DFService.register(this, dfd);
            System.out.println(getLocalName() + ": зарегистрирован в DF как " + SERVICE_TYPE);
        } catch (FIPAException e) {
            e.printStackTrace();
            doDelete();
            return;
        }

        addBehaviour(new CyclicBehaviour() {
            @Override
            public void action() {
                ACLMessage msg = receive();
                if (msg != null) {
                    if ("sum".equals(msg.getLanguage())
                            && msg.getPerformative() == ACLMessage.REQUEST) {

                        String content = msg.getContent();
                        try {
                            String[] parts = content.split(",");
                            int a = Integer.parseInt(parts[0].trim());
                            int b = Integer.parseInt(parts[1].trim());

                            long sum = 0;
                            for (int i = a; i <= b; i++) {
                                sum += i;
                            }

                            ACLMessage reply = msg.createReply();
                            reply.setPerformative(ACLMessage.CONFIRM);
                            reply.setLanguage("sum");
                            reply.setContent(String.valueOf(sum));
                            send(reply);

                            System.out.println(getLocalName() +
                                    ": посчитал сумму [" + a + ".." + b + "] = " + sum);
                        } catch (Exception e) {
                            ACLMessage reply = msg.createReply();
                            reply.setPerformative(ACLMessage.FAILURE);
                            reply.setContent("Ошибка разбора: " + e.getMessage());
                            send(reply);
                        }
                    }
                } else {
                    block();
                }
            }
        });
    }

    @Override
    protected void takeDown() {
        try {
            DFService.deregister(this);
            System.out.println(getLocalName() + ": снят с регистрации в DF");
        } catch (FIPAException e) {
            e.printStackTrace();
        }
    }
}