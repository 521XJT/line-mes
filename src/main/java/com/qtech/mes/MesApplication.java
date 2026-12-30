package com.qtech.mes;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * COB/SMT 摄像头模组产线数字化管控系统 启动类。
 */
@SpringBootApplication
@EnableScheduling
@MapperScan("com.qtech.mes.mapper")
public class MesApplication {

    public static void main(String[] args) {
        SpringApplication.run(MesApplication.class, args);
    }
}
