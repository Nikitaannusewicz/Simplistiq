# ORM — Project Documentation

---

## Why This Exists

This project is not about shipping a production ORM. It is about understanding what every production ORM is doing underneath the abstraction — specifically in Java, where annotation-based reflection and the object-relational mapping problem are foundational concepts that come up in virtually every backend Java interview.

The standard path is: use Spring Data JPA, call `repository.save()`, rows appear in the database. The mechanism stays completely hidden. You can build production systems for years this way and still not be able to answer why Hibernate requires a no-args constructor, what dirty checking actually is, or why detached entities cause problems. Building a small ORM from scratch is the fastest way to make that mechanism visible and permanent.

The specific Java surface area this forces you to touch — annotations, reflection, generics, checked exceptions, design patterns — is also precisely what makes the exercise valuable beyond the ORM concept itself. These are not Java-adjacent topics. They are core to how the language works and what it was designed for.

---

## What an ORM Is

A relational database thinks in tables, rows, and columns. An object-oriented language thinks in objects, fields, and methods. These are two different models for representing data — this gap is called the **object-relational impedance mismatch**. An ORM is the translation layer that bridges them.

Without an ORM, every interaction with the database is written by hand:

```java
PreparedStatement stmt = conn.prepareStatement("SELECT * FROM users WHERE id = ?");
stmt.setLong(1, id);
ResultSet rs = stmt.executeQuery();
User user = new User();
user.setId(rs.getLong("id"));
user.setEmail(rs.getString("email"));
user.setAge(rs.getInt("age"));
```

Every entity. Every field. Every query type. An ORM eliminates this entirely by doing the mapping generically, driven by metadata rather than hardcoded field names.

Every ORM — Hibernate, ActiveRecord, SQLAlchemy, GORM — is built from the same three layers:

**Metadata layer.** The ORM needs to know the relationship between a class and a database table. Modern ORMs express this via annotations on the class itself. At runtime, reflection reads those annotations and builds an internal model — which class maps to which table, which fields map to which columns, which field is the primary key.

**SQL generation layer.** Given the metadata, the ORM can mechanically generate SQL for any CRUD operation. `findAll()` on a `User` repository becomes `SELECT id, email, age FROM users`. `save(user)` with no existing ID becomes `INSERT INTO users (email, age) VALUES (?, ?)`. The SQL is constructed dynamically from the metadata at runtime — not hardcoded anywhere.

**Hydration layer.** The reverse direction. A `ResultSet` comes back from JDBC as a cursor over rows and columns. The ORM instantiates the Java object via reflection, then populates each field by matching column names back to class fields through the metadata model.

These three layers are the complete engine. Hibernate, JPA, and every other full ORM add significant complexity on top — identity maps, dirty checking, lazy loading, session lifecycle management, a full query language — but the core is always the same three layers.

---

## What We Are Building

A runtime, reflection-based ORM that maps annotated Java classes to database tables and executes CRUD operations via raw JDBC. Spring Boot provides only the `DataSource` and the application entry point. Nothing else from the Spring ecosystem is used — no Spring Data, no JPA, no Hibernate.

### The Public API — Annotations

Four annotations form the entire user-facing contract:

```java
@Table(name = "users")           // maps a class to a database table
@Id                               // marks the primary key field
@Column(name = "first_name")     // maps a field to a specific column name
@Column(nullable = false)         // carries constraint metadata
```

A fully annotated entity looks like this:

```java
@Table(name = "users")
public class User {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "email")
    private String email;

    @Column(name = "age")
    private Integer age;

    // no-args constructor required for reflection-based hydration
    public User() {}
}
```

### The Repository Interface

One generic interface defines all supported operations:

```java
public interface CrudRepository<T, ID> {
    T findById(ID id);
    List<T> findAll();
    T save(T entity);          // INSERT if id is null, UPDATE if id is present
    void deleteById(ID id);
}
```

A concrete repository for `User` is:

```java
public class UserRepository extends AbstractRepository<User, Long> {
    public UserRepository(DataSource dataSource) {
        super(dataSource, User.class);
    }
}
```

No method name parsing, no query derivation from method signatures. That level of magic belongs to Hibernate and requires a week of work at minimum.

### Internal Architecture

The ORM is built in four layers. The `CrudRepository` implementation orchestrates them. No layer knows about the layers above it.

```
@Table / @Column / @Id
        │
        ▼
  EntityMetadata          Reads a Class<?> via reflection on first use. Extracts the table
                          name, the primary key field, and a map of Java fields to column
                          names. Cached after the first read — reflection is expensive.
        │
        ▼
    SqlBuilder            Stateless. Receives an EntityMetadata instance and the relevant
                          values. Produces SQL strings: SELECT, INSERT, UPDATE, DELETE.
                          Knows nothing about JDBC and executes nothing.
        │
        ▼
   JdbcExecutor           Receives SQL strings and parameter values. Creates
                          PreparedStatements, executes them, maps ResultSets back to
                          objects via reflection and EntityMetadata. Owns all JDBC
                          interaction and wraps checked SQLExceptions in a custom
                          unchecked OrmException hierarchy.
        │
        ▼
CrudRepository impl       Public interface. Calls the three layers in sequence.
                          Contains no SQL and no direct reflection.
```

### Database

SQLite via a JDBC driver. File-based, zero server setup, one dependency added to the project. Spring Boot configures the `DataSource` in three lines of `application.properties`. The choice is deliberate — infrastructure should not consume any time from the day.

---

## What We Are Consciously Giving Up

The following are out of scope. Each exclusion is a deliberate decision, not an oversight.

**Relations (`@OneToMany`, `@ManyToOne`, `@JoinColumn`).** Modelling relations requires join logic, proxy objects for lazy loading, and a session concept to avoid the N+1 query problem. This is a separate and substantial project. Single-table CRUD is the complete scope.

**DDL generation (`CREATE TABLE`).** The ORM maps classes to existing tables. Generating schema from annotations is a useful feature but orthogonal to the mapping and query execution problem. The table is created manually via a SQL script on startup.

**`findBy` method name parsing.** Parsing `findByEmailAndAgeGreaterThan` into a SQL query requires either runtime proxies or bytecode manipulation. It is the most complex feature in Spring Data and entirely out of scope here.

**Dirty checking.** Hibernate tracks a snapshot of every loaded object and only generates `UPDATE` statements for fields that actually changed. Implementing this requires an identity map and a session lifecycle. Our `save()` updates all columns unconditionally.

**Transactions.** Spring's `@Transactional` handles this at the application level. It is not a Java OOP concern and adds no learning value to this exercise.

**Connection pooling.** HikariCP is configured automatically by Spring Boot. This is already solved.

**Caching.** No first-level or second-level cache. Each call to `findById` goes to the database.

---

## Java Concepts Covered

Building this project forces direct engagement with the following Java-specific features and patterns. These are not incidental — they are the reason the project exists.

- **Custom annotations** — defining `@interface`, setting retention policy (`RUNTIME`), setting target (`FIELD`, `TYPE`), defining attributes with defaults
- **Reflection** — `getDeclaredFields()`, `getAnnotation()`, `getDeclaredConstructor().newInstance()`, `field.setAccessible(true)`, `field.get(object)`, `field.set(object, value)`, generic type introspection
- **Generics** — bounded type parameters (`<T extends Object>`), `Class<T>` tokens passed at construction time, wildcard usage
- **Interfaces vs abstract classes** — `CrudRepository<T, ID>` is an interface defining the contract; `AbstractRepository<T, ID>` is an abstract class holding the shared implementation that concrete repositories extend
- **Builder pattern** — `SqlBuilder` constructs queries incrementally, cleanly separating query construction from execution
- **Checked vs unchecked exceptions** — JDBC throws `SQLException` everywhere (checked); we wrap it in a custom `OrmException` hierarchy (unchecked) to avoid forcing callers to handle JDBC internals
- **Design patterns** — Repository, Builder, Template Method (in the abstract base class)