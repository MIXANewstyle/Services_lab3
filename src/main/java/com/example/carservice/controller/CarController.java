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

    @GetMapping
    public List<Car> getAllCars() {
        return carRepository.findAll();
    }

    // Get by id кэширование
    @GetMapping("/{id}")
    public Car getCarById(@PathVariable String id) throws JsonProcessingException {
        // 1. Засекаем время начала
        long startTime = System.currentTimeMillis();

        String key = "car:" + id;
        String cachedCarJson = redisTemplate.opsForValue().get(key);

        if (cachedCarJson != null) {
            //1. найдено в кеше
            Car car = objectMapper.readValue(cachedCarJson, Car.class);

            long endTime = System.currentTimeMillis();
            System.out.println(">> FROM REDIS: " + (endTime - startTime) + " ms");

            return car;
        }

        // 2. База данных

        Car car = carRepository.findById(id).orElse(null);

        if (car != null) {
            String carJson = objectMapper.writeValueAsString(car);
            redisTemplate.opsForValue().set(key, carJson, 5, TimeUnit.MINUTES);
        }

        long endTime = System.currentTimeMillis();
        System.out.println(">> FROM MONGODB: " + (endTime - startTime) + " ms");

        return car;
    }

    // добавлние
    @PostMapping
    public Car addCar(@RequestBody Car car) {
        return carRepository.save(car);
    }

    // обновление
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

    // удаление
    // Тоже нужно чистить кэш
    @DeleteMapping("/{id}")
    public void deleteCar(@PathVariable String id) {
        carRepository.deleteById(id);

        // Удаляем из кэша
        String key = "car:" + id;
        redisTemplate.delete(key);
    }
}