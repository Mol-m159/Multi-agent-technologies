package agents;

import behaviours.ClientFSMBehaviour;
import common.RestaurantConstants;
import jade.core.Agent;
import jade.core.AID;
import jade.domain.DFService;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.domain.FIPAException;
import jade.util.Logger;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Агент клиента (группы посетителей за одним столиком).
 * Взаимодействует только с:
 *   - HostessAgent  (получить столик),
 *   - WaiterAgent   (отдать заказ, получить доставку, сообщить об уходе).
 */
public class ClientAgent extends Agent {

    private static final long serialVersionUID = 1L;

    private final Logger logger = Logger.getMyLogger(getClass().getName());

    private int visitorCount;
    private int tableNumber = -1;
    private AID hostessAid;
    private AID waiterAid;

    @Override
    protected void setup() {
        Object[] args = getArguments();
        if (args != null && args.length > 0 && args[0] instanceof Integer) {
            this.visitorCount = (Integer) args[0];
        } else {
            this.visitorCount = RestaurantConstants.getRandomVisitorCount();
        }

        logger.info(getLocalName() + ": создан клиент, посетителей=" + visitorCount);

        common.AgentRegistry.registerClient(getLocalName(), this);

        this.hostessAid = discoverFirst("hostess");
        this.waiterAid  = discoverFirst("waiter");

        if (hostessAid == null || waiterAid == null) {
            logger.warning(getLocalName() +
                    ": не найден хостесс или официант, клиент завершается");
            doDelete();
            return;
        }

        addBehaviour(new ClientFSMBehaviour(this));
    }

    @Override
    protected void takeDown() {
        common.AgentRegistry.unregisterClient(getLocalName());
        logger.info(getLocalName() + ": клиент завершил работу");
    }

    public int getVisitorCount() { return visitorCount; }
    public int getTableNumber() { return tableNumber; }
    public void setTableNumber(int tableNumber) { this.tableNumber = tableNumber; }
    public AID getHostessAid() { return hostessAid; }
    public AID getWaiterAid() { return waiterAid; }
    public Logger getLogger() { return logger; }

    private AID discoverFirst(String serviceType) {
        DFAgentDescription template = new DFAgentDescription();
        ServiceDescription sd = new ServiceDescription();
        sd.setType(serviceType);
        template.addServices(sd);
        try {
            DFAgentDescription[] result = DFService.search(this, template);
            if (result != null && result.length > 0) {
                int idx = ThreadLocalRandom.current().nextInt(result.length);
                return result[idx].getName();
            }
        } catch (FIPAException e) {
            logger.warning(getLocalName() + ": ошибка поиска в DF: " + e.getMessage());
        }
        return null;
    }
}