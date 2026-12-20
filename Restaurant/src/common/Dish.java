package common;

import java.io.Serializable;

/**
 * Описание одной позиции меню ресторана.
 */
public class Dish implements Serializable {

    /**
     * Тип блюда
     */
    public enum DishType {
        DRINK,  // напиток
        HOT,    // горячее блюдо
        COLD    // холодное блюдо
    }

    private final String name;
    private final DishType type;
    private final int minCookingTime; // в модельных минутах
    private final int maxCookingTime; // в модельных минутах

    /**
     * @param name            название блюда
     * @param type            тип блюда (DRINK / HOT / COLD)
     * @param minCookingTime  минимальное время приготовления, модельные минуты
     * @param maxCookingTime  максимальное время приготовления, модельные минуты
     */
    public Dish(String name, DishType type, int minCookingTime, int maxCookingTime) {
        this.name = name;
        this.type = type;
        this.minCookingTime = minCookingTime;
        this.maxCookingTime = maxCookingTime;
    }

    public String getName() {
        return name;
    }

    public DishType getType() {
        return type;
    }

    public int getMinCookingTime() {
        return minCookingTime;
    }

    public int getMaxCookingTime() {
        return maxCookingTime;
    }

    /**
     * Случайное время приготовления блюда из заданного диапазона.
     */
    public int getRandomCookingTime(java.util.Random random) {
        if (minCookingTime == maxCookingTime) {
            return minCookingTime;
        }
        return minCookingTime + random.nextInt(maxCookingTime - minCookingTime + 1);
    }

    @Override
    public String toString() {
        return "Dish{" +
                "name='" + name + '\'' +
                ", type=" + type +
                ", time=" + minCookingTime + ".." + maxCookingTime +
                '}';
    }

    /**
     * Сериализует блюдо в строку для передачи в ACL-сообщении.
     * Формат: "name;type;minCookingTime;maxCookingTime".
     */
    public String toMessageString() {
        return name + ";" + type.name() + ";" + minCookingTime + ";" + maxCookingTime;
    }

    /**
     * Восстанавливает блюдо из строки, полученной в ACL-сообщении.
     */
    public static Dish fromMessageString(String s) {
        if (s == null) {
            throw new IllegalArgumentException("Строка блюда не может быть null");
        }
        String[] parts = s.split(";");
        if (parts.length != 4) {
            throw new IllegalArgumentException("Неверный формат блюда: " + s);
        }
        String name = parts[0].trim();
        DishType type = DishType.valueOf(parts[1].trim());
        int min = Integer.parseInt(parts[2].trim());
        int max = Integer.parseInt(parts[3].trim());
        return new Dish(name, type, min, max);
    }
}