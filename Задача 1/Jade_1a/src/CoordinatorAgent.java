import jade.core.AID;
import jade.core.Agent;
import jade.core.behaviours.CyclicBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

import java.util.HashMap;
import java.util.Map;

public class CoordinatorAgent extends Agent {

    // Словарь: conversationId -> [ожидаемое число ответов, накопленная сумма, запросивший AID]
    private final Map<String, PendingRequest> pending = new HashMap<>();

    private static class PendingRequest {
        int expected;
        long sum = 0;
        AID requester;
        PendingRequest(int expected, AID requester) {
            this.expected = expected;
            this.requester = requester;
        }
    }

    @Override
    protected void setup() {
        Object[] args = getArguments();
        if (args == null || args.length == 0) {
            System.err.println("Не переданы адреса вычислителей");
            doDelete();
            return;
        }

        final AID[] calculators = new AID[args.length];
        for (int i = 0; i < args.length; i++) {
            calculators[i] = new AID(args[i].toString().trim(), AID.ISLOCALNAME);
        }
        System.out.println("Координатор запущен. Вычислителей: " + calculators.length);

        addBehaviour(new CyclicBehaviour() {
            @Override
            public void action() {
                MessageTemplate mt = MessageTemplate.and(
                        MessageTemplate.MatchPerformative(ACLMessage.REQUEST),
                        MessageTemplate.MatchLanguage("sum"));
                ACLMessage msg = receive(mt);
                if (msg == null) { block(); return; }

                try {
                    String[] parts = msg.getContent().split(",");
                    int a = Integer.parseInt(parts[0].trim());
                    int b = Integer.parseInt(parts[1].trim());

                    int n = calculators.length;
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
                        req.addReceiver(calculators[i]);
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
                } catch (NumberFormatException e) {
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
}