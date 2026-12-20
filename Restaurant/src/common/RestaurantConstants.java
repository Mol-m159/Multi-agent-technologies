package common;

import java.util.ArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.List;
import java.util.Arrays;
/**
 * Перечисления и стартовые значения конфигурации ресторана.
 */
public final class RestaurantConstants {

    private RestaurantConstants() {

    }
    /**
     * Состояние столика.
     */
    public enum TableState {
        FREE,           // Свободен
        OCCUPIED,       // Занят клиентом
        CLEANING        // Убирается официантом
    }

    /**
     * Состояние заказа.
     */
    public enum OrderState {
        CREATED,        // Заказ создан
        ACCEPTED,       // Заказ принят
        IN_PROGRESS,    // Заказ готовится
        READY,          // Заказ готов
        DELIVERED,      // Заказ доставлен
        COMPLETED,      // Обслуживание завершено
        CANCELLED       // Заказ отменён
    }

    /**
     * Состояние задачи приготовления.
     */
    public enum TaskState {
        CREATED,        // Задача создана
        ASSIGNED,       // Задача назначена
        IN_PROGRESS,    // Готовится
        COMPLETED,      // Готовка завершена
        REFUSED         // Задача отклонена
    }


    public static final int HALL_CAPACITY = 60;                     // Вместимость зала в столиках.
    public static final int RESTAURANT_DURATION = 2;                // Продолжительность моделирования в реальном времени (минуты).
    public static final int MODEL_MINUTES_PER_REAL_MINUTE = 60;     // Соотношение реального и модельного времени
    public static final double AVERAGE_CLIENTS_PER_MINUTE = 0.5;    // Средняя интенсивность поступления клиентов (клиентов в минуту модельного времени).
    public static final double WAITER_RATIO = 0.3;                  // Соотношение количества официантов к количеству столиков.
    public static final double BARTENDER_RATIO = 0.1;               // Соотношение количества барменов к количеству столиков.
    public static final double HOT_COOK_RATIO = 0.3;                // Соотношение количества поваров горячего цеха к количеству столиков.
    public static final double COLD_COOK_RATIO = 0.1;               // Соотношение количества поваров холодного цеха к количеству столиков.
    public static final int DELIVERY_TIME = 1;                      // Время доставки готового заказа к столику (модельные минуты).
    public static final int MIN_MEAL_TIME = 30;                     // Минимальное время пребывания клиента за столиком после получения заказа (модельные минуты).
    public static final int MAX_MEAL_TIME = 60;                     // Максимальное время пребывания клиента за столиком после получения заказа (модельные минуты).
    public static final int MIN_CLEANING_TIME = 2;                  // Минимальное время уборки столика (модельные минуты).
    public static final int MAX_CLEANING_TIME = 10;                 // Максимальное время уборки столика (модельные минуты).
    public static final int MIN_VISITORS = 1;                       // Минимальное количество посетителей за столиком.
    public static final int MAX_VISITORS = 8;                       // Максимальное количество посетителей за столиком.
    public static final int[] VISITOR_WEIGHTS = {                   // Весовые коэффициенты для случайного выбора количества посетителей.
            20, 36, 15, 10, 10, 5, 3, 1
    };


    public static final List<Dish> MENU = Arrays.asList(
            // ---------- Напитки (DRINK) ----------
            new Dish("Морс клюквенный",          Dish.DishType.DRINK,  1,  3),
            new Dish("Квас домашний",            Dish.DishType.DRINK,  1,  3),
            new Dish("Компот из сухофруктов",    Dish.DishType.DRINK,  1,  3),
            new Dish("Чай чёрный",               Dish.DishType.DRINK,  1,  2),
            new Dish("Чай зелёный",              Dish.DishType.DRINK,  1,  2),
            new Dish("Сбитень",                  Dish.DishType.DRINK,  2,  4),

            // ---------- Горячие блюда (HOT) ----------
            new Dish("Борщ",                     Dish.DishType.HOT,   10, 18),
            new Dish("Щи",                       Dish.DishType.HOT,   10, 18),
            new Dish("Солянка мясная",           Dish.DishType.HOT,   12, 20),
            new Dish("Пельмени сибирские",       Dish.DishType.HOT,    8, 15),
            new Dish("Вареники с картофелем",    Dish.DishType.HOT,    8, 15),
            new Dish("Блины с мясом",            Dish.DishType.HOT,    6, 12),
            new Dish("Бефстроганов",             Dish.DishType.HOT,   12, 22),
            new Dish("Котлеты по-киевски",       Dish.DishType.HOT,   14, 24),
            new Dish("Гуляш из говядины",        Dish.DishType.HOT,   12, 20),
            new Dish("Жаркое по-домашнему",      Dish.DishType.HOT,   14, 25),
            new Dish("Каша гречневая с грибами", Dish.DishType.HOT,    6, 12),

            // ---------- Холодные блюда (COLD) ----------
            new Dish("Салат Оливье",             Dish.DishType.COLD,   5, 10),
            new Dish("Салат Винегрет",           Dish.DishType.COLD,   4,  8),
            new Dish("Селёдка под шубой",        Dish.DishType.COLD,   6, 12),
            new Dish("Холодец",                  Dish.DishType.COLD,   3,  6),
            new Dish("Заливное из рыбы",         Dish.DishType.COLD,   4,  8),
            new Dish("Окрошка",                  Dish.DishType.COLD,   5, 10),
            new Dish("Строганина из муксуна",    Dish.DishType.COLD,   4,  8),
            new Dish("Тарталетки с икрой",       Dish.DishType.COLD,   3,  6)
    );
    /**
     * Возвращает случайное количество посетителей за столиком.
     */
    public static int getRandomVisitorCount() {
        int totalWeight = 0;

        for (int weight : VISITOR_WEIGHTS) {
            totalWeight += weight;
        }

        int randomValue = ThreadLocalRandom.current()
                .nextInt(totalWeight);

        int currentWeight = 0;

        for (int i = 0; i < VISITOR_WEIGHTS.length; i++) {
            currentWeight += VISITOR_WEIGHTS[i];

            if (randomValue < currentWeight) {
                return i + MIN_VISITORS;
            }
        }

        return MAX_VISITORS;
    }

    /**
     * Интенсивность в реальном времени (для генератора клиентов).
     */
    public static double getClientsPerRealMinute() {
        return AVERAGE_CLIENTS_PER_MINUTE * MODEL_MINUTES_PER_REAL_MINUTE;
    }

    /**
     * Рассчитывает количество сотрудников на основе вместимости зала и заданной нормы.
     */
    public static int calculateStaffCount(double ratio) {
        return (int) Math.ceil(HALL_CAPACITY * ratio);
    }

    /**
     * Количество официантов.
     */
    public static int getWaiterCount() {
        return calculateStaffCount(WAITER_RATIO);
    }

    /**
     * Количество барменов.
     */
    public static int getBartenderCount() {
        return calculateStaffCount(BARTENDER_RATIO);
    }

    /**
     * Количество поваров горячего цеха.
     */
    public static int getHotCookCount() {
        return calculateStaffCount(HOT_COOK_RATIO);
    }

    /**
     * Количество поваров холодного цеха.
     */
    public static int getColdCookCount() {
        return calculateStaffCount(COLD_COOK_RATIO);
    }

    /**
     *Создает список со случайным составом на заданное число посетителей.
     */
    public static List<Dish> generateRandomDishes(int visitors) {
        List<Dish> result = new ArrayList<>();
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int i = 0; i < visitors; i++) {
            if (rnd.nextDouble() < 0.95) result.add(randomDishOfType(Dish.DishType.DRINK, rnd));
            if (rnd.nextDouble() < 0.75) result.add(randomDishOfType(Dish.DishType.HOT,   rnd));
            if (rnd.nextDouble() < 0.50) result.add(randomDishOfType(Dish.DishType.COLD,  rnd));
        }
        return result;
    }

    private static Dish randomDishOfType(Dish.DishType type, ThreadLocalRandom rnd) {
        List<Dish> candidates = new ArrayList<>();
        for (Dish d : MENU) if (d.getType() == type) candidates.add(d);
        return candidates.get(rnd.nextInt(candidates.size()));
    }
}
