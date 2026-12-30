/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.storage;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.iromu.embabel.smith.studio.storage.entity.AgentSpecEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

public final class SpecsKeyMigration {

	private static final Logger log = LoggerFactory.getLogger(SpecsKeyMigration.class);

	private static final ObjectMapper JSON = new ObjectMapper();

	private static final String TABLE = "specs";

	private static final String NAME = "name";

	private static final String VERSION = "version";

	private static final String CONTENT = "content";

	private static final String NEW_KEY_CONSTRAINT = "specs_name_version_pkey";

	private SpecsKeyMigration() {
	}

	/**
	 * Rebuilds the {@code specs} table when it is keyed by anything other than
	 * {@code (name, version)}.
	 * @param connection an open connection to the database being bound.
	 * @throws SQLException when the table's shape cannot be read or changed.
	 */
	public static void migrateIfNameKeyed(Connection connection) throws SQLException {
		DatabaseMetaData metaData = connection.getMetaData();
		String catalog = connection.getCatalog();
		String table = findTable(metaData, catalog);
		if (table == null) {
			return;
		}
		List<String> key = primaryKeyColumns(metaData, catalog, table);
		if (List.of(NAME, VERSION).equals(key)) {
			return;
		}
		log.info("Rebuilding the {} table key: found {}, expected ({}, {})", table, key, NAME, VERSION);
		rebuild(connection, table, key);
	}

	/**
	 * The name the database stores the specs table under, or {@code null} when it has
	 * none — H2 keeps unquoted identifiers upper case, Postgres lower case, and the
	 * metadata lookup is case-sensitive.
	 * @param metaData the connection metadata.
	 * @param catalog the connection catalog.
	 * @return the stored table name, or {@code null}.
	 * @throws SQLException when the catalog cannot be read.
	 */
	private static String findTable(DatabaseMetaData metaData, String catalog) throws SQLException {
		try (ResultSet rs = metaData.getTables(catalog, null, "%", new String[] { "TABLE" })) {
			while (rs.next()) {
				if (TABLE.equalsIgnoreCase(rs.getString("TABLE_NAME"))) {
					return rs.getString("TABLE_NAME");
				}
			}
		}
		return null;
	}

	private static List<String> primaryKeyColumns(DatabaseMetaData metaData, String catalog, String table)
			throws SQLException {
		List<String> columns = new ArrayList<>();
		try (ResultSet rs = metaData.getPrimaryKeys(catalog, null, table)) {
			while (rs.next()) {
				columns.add(rs.getString("COLUMN_NAME").toLowerCase(Locale.ROOT));
			}
		}
		// Sorted so the comparison is about which columns form the key, not the order
		// they were declared in.
		Collections.sort(columns);
		return columns;
	}

	private static String primaryKeyConstraintName(DatabaseMetaData metaData, String catalog, String table)
			throws SQLException {
		try (ResultSet rs = metaData.getPrimaryKeys(catalog, null, table)) {
			if (rs.next()) {
				return rs.getString("PK_NAME");
			}
		}
		return null;
	}

	private static boolean hasColumn(DatabaseMetaData metaData, String catalog, String table, String column)
			throws SQLException {
		// Listed and matched here rather than passed as a metadata pattern: H2 stores an
		// unquoted identifier upper case and matches a lower-case pattern exactly.
		try (ResultSet rs = metaData.getColumns(catalog, null, table, null)) {
			while (rs.next()) {
				if (column.equalsIgnoreCase(rs.getString("COLUMN_NAME"))) {
					return true;
				}
			}
		}
		return false;
	}

	private static void rebuild(Connection connection, String table, List<String> oldKey) throws SQLException {
		if (!hasColumn(connection.getMetaData(), connection.getCatalog(), table, VERSION)) {
			execute(connection, "ALTER TABLE " + table + " ADD COLUMN " + VERSION + " VARCHAR(255)");
		}
		backfill(connection, table);
		// Both databases accept this form, and it lets the key be added over the column
		// created nullable so it could be populated.
		execute(connection, "ALTER TABLE " + table + " ALTER COLUMN " + VERSION + " SET NOT NULL");
		String constraint = primaryKeyConstraintName(connection.getMetaData(), connection.getCatalog(), table);
		boolean dropped = false;
		if (constraint != null) {
			// Quoted with the name metadata reports — unquoted, a case-folding
			// connection would miss it: H2 names a generated primary key upper case even
			// when it stores table names lower case.
			execute(connection, "ALTER TABLE " + table + " DROP CONSTRAINT \"" + constraint + "\"");
			dropped = true;
		}
		try {
			execute(connection, "ALTER TABLE " + table + " ADD CONSTRAINT " + NEW_KEY_CONSTRAINT + " PRIMARY KEY ("
					+ NAME + ", " + VERSION + ")");
		}
		catch (SQLException ex) {
			if (dropped) {
				// Restore the old constraint so the table is not left without a PK.
				try {
					execute(connection, "ALTER TABLE " + table + " ADD CONSTRAINT \"" + constraint + "\" PRIMARY KEY ("
							+ String.join(", ", oldKey) + ")");
				}
				catch (SQLException restore) {
					log.error("Failed to restore the old primary key constraint after the rebuild failed", restore);
				}
			}
			throw ex;
		}
		log.info("Rebuilt the {} table key from {} to ({}, {}), keeping the stored rows", table, oldKey, NAME, VERSION);
	}

	/**
	 * Gives every stored row the version its own {@code content} declares, so the new key
	 * is populated before it is enforced. When duplicate names exist (a hypothetical for
	 * the documented legacy shape, but possible in a surrogate-keyed table), the highest
	 * version per name is kept and the collapse is logged.
	 * @param connection the connection to the bound database.
	 * @param table the stored specs table name.
	 * @throws SQLException when a row cannot be read or updated.
	 */
	private static void backfill(Connection connection, String table) throws SQLException {
		Map<String, String> versions = new LinkedHashMap<>();
		try (Statement statement = connection.createStatement();
				ResultSet rs = statement.executeQuery("SELECT " + NAME + ", " + CONTENT + " FROM " + table)) {
			while (rs.next()) {
				String name = rs.getString(1);
				String version = declaredVersion(rs.getString(2));
				String existing = versions.get(name);
				if (existing != null && !existing.equals(version)) {
					log.warn(
							"Duplicate spec name '{}' with conflicting versions '{}' and '{}'; "
									+ "keeping the lexicographically higher version for the new key",
							name, existing, version);
					if (version.compareTo(existing) > 0) {
						versions.put(name, version);
					}
				}
				else {
					versions.put(name, version);
				}
			}
		}
		try (PreparedStatement update = connection
			.prepareStatement("UPDATE " + table + " SET " + VERSION + " = ? WHERE " + NAME + " = ?")) {
			for (Map.Entry<String, String> row : versions.entrySet()) {
				update.setString(1, row.getValue());
				update.setString(2, row.getKey());
				update.executeUpdate();
			}
		}
	}

	/**
	 * The version a stored {@code content} document declares at {@code manifest.version}.
	 * @param content the serialized spec, possibly {@code null} or unreadable.
	 * @return the declared version, or {@link AgentSpecEntity#DEFAULT_VERSION}.
	 */
	private static String declaredVersion(String content) {
		if ((content == null) || content.isBlank()) {
			return AgentSpecEntity.DEFAULT_VERSION;
		}
		try {
			JsonNode version = JSON.readTree(content).path("manifest").path("version");
			String declared = version.asText("");
			return (declared == null || declared.isBlank()) ? AgentSpecEntity.DEFAULT_VERSION : declared;
		}
		catch (Exception ex) {
			// An unreadable row is still worth keeping; it just has no version to claim.
			return AgentSpecEntity.DEFAULT_VERSION;
		}
	}

	private static void execute(Connection connection, String sql) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			statement.execute(sql);
		}
	}

}
