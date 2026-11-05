import jade.core.Agent;
import jade.core.AID;
import jade.core.behaviours.*;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

import java.util.*;

public class NodeAgent extends Agent {

    private final Set<String> neighbours = new HashSet<>();
    private final Map<String, Search> searches = new HashMap<>();

    @Override
    protected void setup() {
        Object[] args = getArguments();
        if (args != null) {
            for (int i = 1; i < args.length; i++) neighbours.add(args[i].toString());
        }
        System.out.println("[" + getLocalName() + "] соседи: " + neighbours);

        addBehaviour(new CyclicBehaviour(this) {
            @Override
            public void action() {
                ACLMessage msg = receive(MessageTemplate.or(
                        MessageTemplate.MatchPerformative(ACLMessage.REQUEST),
                        MessageTemplate.or(
                                MessageTemplate.MatchPerformative(ACLMessage.CFP),
                                MessageTemplate.or(
                                        MessageTemplate.MatchPerformative(ACLMessage.INFORM),
                                        MessageTemplate.MatchPerformative(ACLMessage.FAILURE)))));
                if (msg == null) { block(); return; }
                NodeAgent.this.handle(msg);
            }
        });
    }

    private void handle(ACLMessage msg) {
        switch (msg.getPerformative()) {
            case ACLMessage.REQUEST:
                startSearch(msg, true);
                break;
            case ACLMessage.CFP:
                startSearch(msg, false);
                break;
            case ACLMessage.INFORM:
            case ACLMessage.FAILURE:
                deliverResponse(msg);
                break;
        }
    }

    /** Запуск поиска. isRequest=true — от инициатора, false — от соседа. */
    private void startSearch(ACLMessage msg, boolean isRequest) {
        String target = msg.getContent();
        String from = msg.getSender().getLocalName();
        String parentConvId  = msg.getConversationId();

        Set<String> visited = new HashSet<>();
        String v = msg.getUserDefinedParameter("visited");
        if (v != null) for (String s : v.split(",")) if (!s.isEmpty()) visited.add(s);
        visited.add(from);
        visited.add(getLocalName());

        String myConvId = parentConvId + "/" + getLocalName() + "/" + System.nanoTime();

        Search s = new Search(myConvId, parentConvId, target, msg.getSender(), isRequest, visited);
        searches.put(myConvId, s);
        s.step();
    }

    private void deliverResponse(ACLMessage msg) {
        Search s = searches.get(msg.getConversationId());
        if (s == null) return;
        s.onResponse(msg);
    }

    private class Search {
        final String myConvId;
        final String parentConvId;
        final String target;
        final AID requester;
        final boolean isRequest;
        final Set<String> visited;
        final Set<String> pending = new HashSet<>();
        boolean finished = false;

        Search(String myConvId, String parentConvId, String target,
               AID requester, boolean isRequest, Set<String> visited) {
            this.myConvId = myConvId;
            this.parentConvId = parentConvId;
            this.target = target;
            this.requester = requester;
            this.isRequest = isRequest;
            this.visited = visited;
        }

        void step() {
            if (getLocalName().equals(target)) { finishWithRoute(getLocalName()); return; }

            List<AID> recipients = new ArrayList<>();
            for (String n : neighbours)
                if (!visited.contains(n)) recipients.add(new AID(n, AID.ISLOCALNAME));

            if (recipients.isEmpty()) { finishFailure(); return; }

            StringBuilder sb = new StringBuilder();
            for (String s : visited) sb.append(s).append(',');
            sb.append(getLocalName());

            ACLMessage cfp = new ACLMessage(ACLMessage.CFP);
            cfp.setConversationId(myConvId);            // <-- уникальный
            cfp.setContent(target);
            cfp.addUserDefinedParameter("visited", sb.toString());
            for (AID r : recipients) { cfp.addReceiver(r); pending.add(r.getLocalName()); }
            send(cfp);
        }

        void onResponse(ACLMessage msg) {
            if (finished) return;
            String from = msg.getSender().getLocalName();
            pending.remove(from);

            if (msg.getPerformative() == ACLMessage.INFORM
                    && msg.getContent() != null && !msg.getContent().isEmpty()) {
                finishWithRoute(getLocalName() + "\n" + msg.getContent());
                return;
            }
            if (pending.isEmpty()) finishFailure();
        }

        void finishWithRoute(String route) {
            if (finished) return;
            finished = true;
            searches.remove(myConvId);

            ACLMessage reply = new ACLMessage(isRequest ? ACLMessage.CONFIRM : ACLMessage.INFORM);
            reply.addReceiver(requester);
            reply.setConversationId(parentConvId);      // <-- id родителя
            reply.setContent(route);
            send(reply);
        }

        void finishFailure() {
            if (finished) return;
            finished = true;
            searches.remove(myConvId);

            ACLMessage reply = new ACLMessage(isRequest ? ACLMessage.DISCONFIRM : ACLMessage.FAILURE);
            reply.addReceiver(requester);
            reply.setConversationId(parentConvId);      // <-- id родителя
            reply.setContent("");
            send(reply);
        }
    }
}