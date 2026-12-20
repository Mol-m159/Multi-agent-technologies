package agents;

import behaviours.HostessRequestBehaviour;
import common.RestaurantConstants;
import jade.core.Agent;
import jade.domain.DFService;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.domain.FIPAException;
import jade.util.Logger;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Агент хостесс.
 * Отвечает за учёт столиков зала:
 *   - знает общее количество столиков (RestaurantConstants.HALL_CAPACITY);
 *   - хранит множество занятых столиков;
 *   - по запросу клиента (RESERVE_TABLE) выдаёт свободный столик
 *     или отказывает, если свободных нет;
 *   - освобождает столик по уведомлению от официанта
 *     (TABLE_CLEANED:<tableNumber>).
 */
public class HostessAgent extends Agent {

    private static final long serialVersionUID = 1L;

    private final Logger logger = Logger.getMyLogger(getClass().getName());

    private final Set<Integer> occupiedTables = new HashSet<>();

    @Override
    protected void setup() {
        logger.info(getLocalName() + ": хостесс на месте, всего столиков = "
                + RestaurantConstants.HALL_CAPACITY);

        registerInDF();
        common.AgentRegistry.registerHostess(getLocalName(), this);
        addBehaviour(new HostessRequestBehaviour(this));
    }

    @Override
    protected void takeDown() {
        common.AgentRegistry.unregisterHostess(getLocalName());
        try {
            DFService.deregister(this);
        } catch (FIPAException e) {
            logger.warning(getLocalName()
                    + ": ошибка дерегистрации из DF: " + e.getMessage());
        }

        logger.info(getLocalName() + ": хостесса завершила работу");
    }

    private void registerInDF() {
        DFAgentDescription dfd = new DFAgentDescription();
        dfd.setName(getAID());

        ServiceDescription sd = new ServiceDescription();
        sd.setType("hostess");
        sd.setName("hostess-service");
        dfd.addServices(sd);

        try {
            DFService.register(this, dfd);
            logger.info(getLocalName() + ": зарегистрирована в DF как 'hostess'");
        } catch (FIPAException e) {
            logger.warning(getLocalName() + ": ошибка регистрации в DF: " + e.getMessage());
        }
    }


    /**
     * Пытается зарезервировать свободный столик.
     * @return номер столика (1..HALL_CAPACITY) или -1, если свободных нет.
     */
    public synchronized int reserveTable() {
        for (int table = 1; table <= RestaurantConstants.HALL_CAPACITY; table++) {
            if (!occupiedTables.contains(table)) {
                occupiedTables.add(table);
                logger.info(getLocalName() + ": столик №" + table +
                        " занят, занято " + occupiedTables.size() +
                        " из " + RestaurantConstants.HALL_CAPACITY);
                common.StatisticsCollector.get().sampleOccupiedTables(occupiedTables.size());
                return table;
            }
        }
        logger.info(getLocalName() + ": свободных столиков нет (занято " +
                occupiedTables.size() + " из " + RestaurantConstants.HALL_CAPACITY + ")");
        return -1;
    }

    /**
     * Освобождает столик после уборки официантом.
     * @return true, если столик был занят и освобождён; false — если не был занят.
     */
    public synchronized boolean releaseTable(int tableNumber) {
        boolean removed = occupiedTables.remove(tableNumber);
        if (removed) {
            logger.info(getLocalName() + ": столик №" + tableNumber +
                    " освобождён, занято " + occupiedTables.size() +
                    " из " + RestaurantConstants.HALL_CAPACITY);
            common.StatisticsCollector.get().sampleOccupiedTables(occupiedTables.size());
        } else {
            logger.warning(getLocalName() + ": попытка освободить незанятый столик №"
                    + tableNumber);
        }
        return removed;
    }

    /** Количество занятых столиков */
    public synchronized int getOccupiedCount() {
        return occupiedTables.size();
    }

    /** Количество свободных столиков. */
    public synchronized int getFreeCount() {
        return RestaurantConstants.HALL_CAPACITY - occupiedTables.size();
    }

    /** Копия множества занятых столиков (только чтение). */
    public synchronized Set<Integer> getOccupiedTables() {
        return Collections.unmodifiableSet(new HashSet<>(occupiedTables));
    }

    public Logger getLogger() {
        return logger;
    }


}