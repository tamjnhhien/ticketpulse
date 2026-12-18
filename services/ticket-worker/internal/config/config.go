// Package config loads ticket-worker settings from environment variables.
package config

import (
	"fmt"
	"net"
	"net/url"
	"os"
	"strconv"
)

type Config struct {
	PostgresHost     string
	PostgresPort     string
	PostgresDB       string
	PostgresUser     string
	PostgresPassword string

	RabbitHost     string
	RabbitPort     string
	RabbitUser     string
	RabbitPassword string
	Prefetch       int

	MinioEndpoint  string
	MinioAccessKey string
	MinioSecretKey string
	MinioBucket    string

	HTTPAddr string
}

func Load() (Config, error) {
	prefetch, err := strconv.Atoi(env("PREFETCH", "5"))
	if err != nil || prefetch < 1 {
		return Config{}, fmt.Errorf("PREFETCH must be a positive integer, got %q", os.Getenv("PREFETCH"))
	}
	return Config{
		PostgresHost:     env("POSTGRES_HOST", "localhost"),
		PostgresPort:     env("POSTGRES_PORT", "5432"),
		PostgresDB:       env("POSTGRES_DB", "ticketpulse"),
		PostgresUser:     env("POSTGRES_USER", "ticketpulse"),
		PostgresPassword: env("POSTGRES_PASSWORD", "ticketpulse_dev"),
		RabbitHost:       env("RABBITMQ_HOST", "localhost"),
		RabbitPort:       env("RABBITMQ_PORT", "5672"),
		RabbitUser:       env("RABBITMQ_USER", "ticketpulse"),
		RabbitPassword:   env("RABBITMQ_PASS", "ticketpulse_dev"),
		Prefetch:         prefetch,
		MinioEndpoint:    env("MINIO_ENDPOINT", "localhost:9000"),
		MinioAccessKey:   env("MINIO_ROOT_USER", "ticketpulse"),
		MinioSecretKey:   env("MINIO_ROOT_PASSWORD", "ticketpulse_dev"),
		MinioBucket:      env("MINIO_BUCKET", "tickets"),
		HTTPAddr:         env("HTTP_ADDR", ":8082"),
	}, nil
}

func (c Config) PostgresDSN() string {
	u := url.URL{
		Scheme:   "postgres",
		User:     url.UserPassword(c.PostgresUser, c.PostgresPassword),
		Host:     net.JoinHostPort(c.PostgresHost, c.PostgresPort),
		Path:     c.PostgresDB,
		RawQuery: "sslmode=disable&application_name=ticket-worker",
	}
	return u.String()
}

func (c Config) AMQPURL() string {
	u := url.URL{
		Scheme: "amqp",
		User:   url.UserPassword(c.RabbitUser, c.RabbitPassword),
		Host:   net.JoinHostPort(c.RabbitHost, c.RabbitPort),
		Path:   "/",
	}
	return u.String()
}

func env(key, fallback string) string {
	if v, ok := os.LookupEnv(key); ok && v != "" {
		return v
	}
	return fallback
}
