/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio.storage;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

import com.embabel.smith.studio.storage.repository.AgentsPackRepository;
import com.embabel.smith.studio.storage.repository.DiscoveryRepository;
import com.embabel.smith.studio.storage.repository.PackFileRepository;
import com.embabel.smith.studio.storage.repository.PackRepository;
import com.embabel.smith.studio.storage.repository.TraceRepository;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;

import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * One bound database: a Hikari connection pool, a programmatically built
 * {@code EntityManagerFactory}, the repository proxies, and a transaction template.
 * Nothing here is a Spring-managed bean — {@link StorageContext} builds a binding,
 * verifies connectivity, atomically swaps it in, and destroys the previous one on rebind.
 * <p>
 * Because the repositories are created outside a Spring context, their
 * {@code @Transactional} methods carry no interceptor; every operation must run inside
 * {@link #tx()}.
 *
 * @author Ivan Rodriguez
 */
public final class StorageBinding {

	private final HikariDataSource dataSource;

	private final LocalContainerEntityManagerFactoryBean emf;

	private final TransactionTemplate tx;

	private final PackRepository packs;

	private final PackFileRepository packFiles;

	private final AgentsPackRepository agentsPacks;

	private final DiscoveryRepository discoveries;

	private final TraceRepository traces;

	private StorageBinding(HikariDataSource dataSource, LocalContainerEntityManagerFactoryBean emf,
			TransactionTemplate tx, PackRepository packs, PackFileRepository packFiles,
			AgentsPackRepository agentsPacks, DiscoveryRepository discoveries, TraceRepository traces) {
		this.dataSource = dataSource;
		this.emf = emf;
		this.tx = tx;
		this.packs = packs;
		this.packFiles = packFiles;
		this.agentsPacks = agentsPacks;
		this.discoveries = discoveries;
		this.traces = traces;
	}

	/**
	 * Builds and verifies a binding for the endpoint. A test query and the packs key
	 * migration run before anything is returned; if the endpoint is unreachable, the
	 * partially built resources are torn down and the caller keeps its previous binding.
	 * @param settings the database endpoint to bind.
	 * @return the verified binding.
	 */
	public static StorageBinding create(StorageSettings.DbSettings settings) {
		HikariDataSource ds = new HikariDataSource();
		ds.setJdbcUrl(settings.url());
		ds.setUsername(settings.user());
		ds.setPassword(settings.password());
		ds.setMaximumPoolSize(5);
		ds.setPoolName("smith-studio-storage");
		try {
			verifyConnectivity(ds);
			migratePacksKey(ds);
		}
		catch (RuntimeException ex) {
			ds.close();
			throw ex;
		}

		LocalContainerEntityManagerFactoryBean emfBean = new LocalContainerEntityManagerFactoryBean();
		emfBean.setDataSource(ds);
		emfBean.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
		emfBean.setPackagesToScan("com.embabel.smith.studio.storage.entity");
		Properties jpa = new Properties();
		jpa.setProperty("hibernate.hbm2ddl.auto", "update");
		emfBean.setJpaProperties(jpa);
		try {
			emfBean.afterPropertiesSet();
		}
		catch (RuntimeException ex) {
			ds.close();
			throw ex;
		}

		EntityManagerFactory emf = emfBean.getObject();
		JpaTransactionManager txManager = new JpaTransactionManager();
		txManager.setEntityManagerFactory(emf);
		txManager.afterPropertiesSet();
		TransactionTemplate tx = new TransactionTemplate(txManager);
		// A shared EntityManager proxy: each repository call joins the transaction the
		// transaction template started, or opens a short session.
		EntityManager sharedEm = SharedEntityManagerCreator.createSharedEntityManager(emf);
		JpaRepositoryFactory factory = new JpaRepositoryFactory(sharedEm);
		return new StorageBinding(ds, emfBean, tx, factory.getRepository(PackRepository.class),
				factory.getRepository(PackFileRepository.class), factory.getRepository(AgentsPackRepository.class),
				factory.getRepository(DiscoveryRepository.class), factory.getRepository(TraceRepository.class));
	}

	private static void verifyConnectivity(HikariDataSource ds) {
		try (Connection c = ds.getConnection();
				Statement st = c.createStatement();
				ResultSet rs = st.executeQuery("SELECT 1")) {
			rs.next();
		}
		catch (Exception ex) {
			throw new IllegalStateException("Cannot connect to the storage database: " + ex.getMessage(), ex);
		}
	}

	/**
	 * Puts an existing packs table onto the current key before Hibernate sees it. It has
	 * to happen here: {@code hbm2ddl.auto = update} would add the missing key column as
	 * NOT NULL to a table that still has rows.
	 * @param ds the pool of the database being bound.
	 */
	private static void migratePacksKey(HikariDataSource ds) {
		try (Connection c = ds.getConnection()) {
			PacksKeyMigration.migrateIfNameKeyed(c);
		}
		catch (SQLException ex) {
			throw new IllegalStateException("Cannot re-key the packs table: " + ex.getMessage(), ex);
		}
	}

	/**
	 * The packs repository for this binding.
	 * @return the packs repository.
	 */
	public PackRepository packs() {
		return this.packs;
	}

	/**
	 * The pack-files repository for this binding — the files a pack carries in its
	 * {@code skills/} folder.
	 * @return the pack-files repository.
	 */
	public PackFileRepository packFiles() {
		return this.packFiles;
	}

	/**
	 * The agents-packs repository for this binding.
	 * @return the agents-packs repository.
	 */
	public AgentsPackRepository agentsPacks() {
		return this.agentsPacks;
	}

	/**
	 * The discovery-history repository for this binding.
	 * @return the discovery-history repository.
	 */
	public DiscoveryRepository discoveries() {
		return this.discoveries;
	}

	/**
	 * The traces repository for this binding.
	 * @return the traces repository.
	 */
	public TraceRepository traces() {
		return this.traces;
	}

	/**
	 * The transaction template; run every repository operation inside it.
	 * @return the transaction template.
	 */
	public TransactionTemplate tx() {
		return this.tx;
	}

	/**
	 * True once the connection pool has been closed (after a rebind or shutdown).
	 * @return true once the connection pool has been closed.
	 */
	public boolean isPoolClosed() {
		return this.dataSource.isClosed();
	}

	/** Closes the connection pool and destroys the EntityManagerFactory. Idempotent. */
	public void close() {
		try {
			this.emf.destroy();
		}
		catch (RuntimeException ignored) {
			// The EMF may already be closed; the pool close below still runs.
		}
		this.dataSource.close();
	}

}
