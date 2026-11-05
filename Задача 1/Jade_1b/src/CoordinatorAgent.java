import jade.core.AID;
import jade.core.Agent;
import jade.core.behaviours.CyclicBehaviour;
import jade.core.behaviours.TickerBehaviour;
import jade.domain.DFService;
import jade.domain.FIPAException;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CoordinatorAgent extends Agent {

    private volatile List<AID> calculators = new ArrayList<>();
    private final Map<String, PendingRequest> pending = new HashMap<>();
    private static final long REFRESH_PERIOD = 500;

    private static class PendingRequest {
        int expected;
        long sum = 0;
        final AID requester;
        PendingRequest(int expected, AID requester) {
            this.expected = expected;
            this.requester = requester;
        }
    }

    @Override
    protected void setup() {
        System.out.println("Координатор " + getLocalName() + " запущен");
        addBehaviour(new TickerBehaviour(this, REFRESH_PERIOD) {
            @Override
            protected void onTick() {
                refreshCalculators();
            }
        });
        refreshCalculators();

        addBehaviour(new CyclicBehaviour() {
            @Override
            public void action() {
                MessageTemplate mt = MessageTemplate.and(
                        MessageTemplate.MatchPerformative(ACLMessage.REQUEST),
                        MessageTemplate.MatchLanguage("sum"));
                ACLMessage msg = receive(mt);
                if (msg == null) { block(); return; }

                List<AID> targets = new ArrayList<>(calculators);
                if (targets.isEmpty()) {
                    ACLMessage reply = msg.createReply();
                    reply.setPerformative(ACLMessage.FAILURE);
                    reply.setContent("Нет зарегистрированных вычислителей");
                    send(reply);
                    return;
                }

                try {
                    String[] parts = msg.getContent().split(",");
                    int a = Integer.parseInt(parts[0].trim());
                    int b = Integer.parseInt(parts[1].trim());

                    int n = targets.size();
                    int total = b - a + 1;
                    if (total <= 0) {
                        ACLMessage reply = msg.createReply();
                        reply.setPerformative(ACLMessage.CONFIRM);
                        reply.setLanguage("sum");
                        reply.setContent("0");
                        send(reply);
                        return;
                    }

                    int base = total / n;
                    int rem  = total % n;

                    String convId = msg.getConversationId() != null
                            ? msg.getConversationId()
                            : "sum-" + System.currentTimeMillis() + "-" + hashCode();

                    PendingRequest pr = new PendingRequest(n, msg.getSender());
                    pending.put(convId, pr);

                    int start = a;
                    for (int i = 0; i < n; i++) {
                        int chunk = base + (i < rem ? 1 : 0);
                        if (chunk == 0) continue;
                        int end = start + chunk - 1;

                        ACLMessage req = new ACLMessage(ACLMessage.REQUEST);
                        req.addReceiver(targets.get(i));
                        req.setLanguage("sum");
                        req.setConversationId(convId);
                        req.setContent(start + "," + end);
                        send(req);

                        start = end + 1;
                    }

                    System.out.println(getLocalName() +
                            ": распределил [" + a + ".." + b + "] между " + n + " вычислителями");

                } catch (Exception e) {
                    ACLMessage reply = msg.createReply();
                    reply.setPerformative(ACLMessage.FAILURE);
                    reply.setContent("Ошибка координатора: " + e.getMessage());
                    send(reply);
                }
            }
        });

        addBehaviour(new CyclicBehaviour() {
            @Override
            public void action() {
                MessageTemplate mt = MessageTemplate.and(
                        MessageTemplate.MatchPerformative(ACLMessage.CONFIRM),
                        MessageTemplate.MatchLanguage("sum"));
                ACLMessage msg = receive(mt);
                if (msg == null) { block(); return; }

                String convId = msg.getConversationId();
                PendingRequest pr = pending.get(convId);
                if (pr == null) return;

                try {
                    pr.sum += Long.parseLong(msg.getContent().trim());
                } catch (NumberFormatException ignored) {
                    pr.sum += 0;
                }
                pr.expected--;

                if (pr.expected == 0) {
                    ACLMessage reply = new ACLMessage(ACLMessage.CONFIRM);
                    reply.addReceiver(pr.requester);
                    reply.setLanguage("sum");
                    reply.setConversationId(convId);
                    reply.setContent(String.valueOf(pr.sum));
                    send(reply);
                    pending.remove(convId);

                    System.out.println(getLocalName() +
                            ": итоговая сумма = " + pr.sum + " (convId=" + convId + ")");
                }
            }
        });
    }

    private void refreshCalculators() {
        DFAgentDescription template = new DFAgentDescription();
        ServiceDescription sd = new ServiceDescription();
        sd.setType(CalculatorAgent.SERVICE_TYPE);
        template.addServices(sd);

        try {
            DFAgentDescription[] found = DFService.search(this, template);
            List<AID> newList = new ArrayList<>(found.length);
            for (DFAgentDescription d : found) {
                newList.add(d.getName());
            }

            // Если состав изменился — логируем
            if (!newList.equals(calculators)) {
                calculators = newList;
                System.out.println(getLocalName() +
                        ": обновлён список вычислителей ("
                        + newList.size() + "): " + newList);
            }
        } catch (FIPAException e) {
            e.printStackTrace();
        }
    }
}