import jade.core.Agent;
import jade.core.behaviours.CyclicBehaviour;
import jade.lang.acl.ACLMessage;

public class CalculatorAgent extends Agent {

    @Override
    protected void setup() {
        System.out.println("Вычислитель " + getAID().getLocalName() + " запущен");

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
}