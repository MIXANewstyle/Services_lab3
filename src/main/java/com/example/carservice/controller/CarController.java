package com.example.carservice.controller;

import com.example.carservice.model.Car;
import com.example.carservice.repository.CarRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/cars")
public class CarController {

    private final CarRepository carRepository;

    // Инструмент для работы с Redis (пишет и читает строки)
    private final StringRedisTemplate redisTemplate;

    // Инструмент для превращения Java-объектов в JSON и обратно
    private final ObjectMapper objectMapper = new ObjectMapper();


    // Внедряем зависимости через конструктор
    public CarController(CarRepository carRepository, StringRedisTemplate redisTemplate) {
        this.carRepository = carRepository;
        this.redisTemplate = redisTemplate;
    }

    // --- GET ALL (Без кэша или с кэшем списка - пока оставим без, это сложнее) ---
    @GetMapping
    public List<Car> getAllCars() {
        return carRepository.findAll();
    }

    // --- GET BY ID (С КЭШИРОВАНИЕМ) ---
    @GetMapping("/{id}")
    public Car getCarById(@PathVariable String id) throws JsonProcessingException {
        // 1. Формируем уникальный ключ для Redis
        String key = "car:" + id;

        // 2. Пытаемся найти данные в кэше (Redis)
        String cachedCarJson = redisTemplate.opsForValue().get(key);

        if (cachedCarJson != null) {
            // CACHE HIT (Попадание в кэш)
            System.out.println("Returning from Redis: " + id); // Для наглядности в консоли
            // Превращаем JSON-строку обратно в объект Car
            return objectMapper.readValue(cachedCarJson, Car.class);
        }

        // 3. CACHE MISS (В кэше нет) -> Идем в Базу Данных
        System.out.println("Returning from MongoDB: " + id);
        Car car = carRepository.findById(id).orElse(null);

        if (car != null) {
            // 4. Если нашли в базе — сохраняем в Redis на будущее
            String carJson = objectMapper.writeValueAsString(car);

            // Записываем в Redis с временем жизни 5 минут (чтобы данные не протухали навечно)
            redisTemplate.opsForValue().set(key, carJson, 5, TimeUnit.MINUTES);
        }

        return car;
    }

    // --- POST (Добавление) ---
    @PostMapping
    public Car addCar(@RequestBody Car car) {
        return carRepository.save(car);
    }

    // --- PUT (Обновление) ---
    // ВАЖНО: Если мы обновляем машину, нужно удалить старую запись из кэша!
    // Иначе клиент будет получать старые данные из Redis, хотя в MongoDB они новые.
    @PutMapping("/{id}")
    public Car updateCar(@PathVariable String id, @RequestBody Car carDetails) {
        Optional<Car> carOptional = carRepository.findById(id);

        if (carOptional.isPresent()) {
            Car existingCar = carOptional.get();
            existingCar.setBrand(carDetails.getBrand());
            existingCar.setModel(carDetails.getModel());
            existingCar.setYear(carDetails.getYear());
            existingCar.setPrice(carDetails.getPrice());

            Car savedCar = carRepository.save(existingCar);

            // Очищаем кэш для этого ID (Invalidation)
            String key = "car:" + id;
            redisTemplate.delete(key);

            return savedCar;
        }
        return null;
    }

    // --- DELETE (Удаление) ---
    // Тоже нужно чистить кэш
    @DeleteMapping("/{id}")
    public void deleteCar(@PathVariable String id) {
        carRepository.deleteById(id);

        // Удаляем из кэша
        String key = "car:" + id;
        redisTemplate.delete(key);
    }
}