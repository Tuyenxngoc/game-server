<div align="center">
  <img src="src/main/resources/images/icon.png" alt="Game Server Icon" width="96" />
  <h1>Multiplayer Turn-Based Game Server</h1>
  <p>
    A high-concurrency, server-authoritative TCP game server for 2D turn-based artillery combat, built from scratch with <strong>Java 21 (Virtual Threads)</strong>, <strong>Netty 4</strong>, and <strong>MySQL</strong>.
  </p>

  <p>
    <img src="https://img.shields.io/badge/Java-21-orange?logo=openjdk&logoColor=white" alt="Java 21" />
    <img src="https://img.shields.io/badge/Netty-4.1-blue" alt="Netty 4.1" />
    <img src="https://img.shields.io/badge/MySQL-9.2-4479A1?logo=mysql&logoColor=white" alt="MySQL" />
    <img src="https://img.shields.io/badge/HikariCP-5.1-green" alt="HikariCP" />
    <img src="https://img.shields.io/badge/Maven-Build-C71A36?logo=apachemaven&logoColor=white" alt="Maven" />
  </p>
</div>

---

## Overview

This repository is a full-featured backend (~220+ Java classes) powering real-time matchmaking, turn-based artillery combat, clan systems, economy, and leaderboards over a **custom encrypted binary TCP protocol**.

Rather than relying on heavy frameworks (e.g., Spring/Hibernate), the server is engineered with explicit lifecycle management, raw JDBC with HikariCP connection pooling, and Netty's non-blocking I/O combined with Java 21 Virtual Threads for predictable low-latency gameplay.

---

## Key Engineering Highlights

- **Custom Binary TCP Protocol & Encryption (Netty 4):** Handles ~80 compact binary commands (`DataInputStream`/`DataOutputStream`) instead of JSON to minimize bandwidth. Implements a **Diffie-Hellman key exchange** handshake that dynamically swaps the Netty pipeline from plain to encrypted codecs, plus a strict pre-authentication command whitelist.
- **Java 21 Virtual Threads Concurrency Model:** Each TCP `Session` runs its own virtual-thread-per-task executor, ensuring sequential per-connection message processing without coarse-grained locking. Active matches run on a shared `ScheduledExecutorService` where all combat state mutations stay single-threaded per match.
- **Server-Authoritative Physics & Combat Engine:** Computes wind, terrain destruction/collision, 50+ projectile types (`BulletFactory`), special item effects (shields, nukes, portals), and 19 distinct Boss AI behaviors entirely server-side to prevent client-side cheating.
- **High-Performance Data Layer:** 19 DAO classes built on raw JDBC + **HikariCP** with explicit transaction/rollback management, **BCrypt** password hashing, brute-force login rate limiting (`LoginRateLimiterService`), and startup binary resource caching (`GameDataService`) for fast client synchronization.
- **Zero-Framework Dependency Wiring:** Lightweight custom `BeanRegistry` and `ApplicationContext` manage deterministic startup ordering (Configs → Database → DAOs → Services → Managers → Netty Server) with zero reflection overhead.

---

## System Architecture

```mermaid
flowchart LR
    Client["Mobile Client<br/>(Binary TCP)"] <-->|"Diffie-Hellman<br/>Encrypted Stream"| Netty["Netty 4 Pipeline<br/>(Decoder / Encoder)"]
    Netty --> Session["Session<br/>(Java 21 Virtual Thread)"]
    Session --> Router["MessageRouter<br/>(~80 Command IDs)"]
    Router --> Handlers["16 Message Handlers<br/>(Auth, Fight, Shop, Clan, ...)"]
    Handlers --> Combat["Combat & Matchmaking<br/>(RoomManager, FightManager, Boss AI)"]
    Handlers --> Services["Domain Services<br/>(Clan, Leaderboard, RateLimiter)"]
    Combat --> DAOs["19 DAO Classes<br/>(Raw JDBC + HikariCP)"]
    Services --> DAOs
    DAOs <--> DB[("MySQL Database")]
