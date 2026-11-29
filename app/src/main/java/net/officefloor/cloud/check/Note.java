package net.officefloor.cloud.check;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Note kept in the database for its owner.
 *
 * @author Daniel Sagenschneider
 */
@Entity
@Table(name = "check_note")
public class Note {

	/**
	 * Identifier. A UUID, as DSQL has no sequences.
	 */
	@Id
	private UUID id;

	/**
	 * Cognito subject of the user who owns the note.
	 */
	@Column(nullable = false, length = 64)
	private String owner;

	@Column(nullable = false, length = 1000)
	private String text;

	@Column(nullable = false)
	private OffsetDateTime created;

	public Note() {
	}

	public Note(String owner, String text, OffsetDateTime created) {
		this.id = UUID.randomUUID();
		this.owner = owner;
		this.text = text;
		this.created = created;
	}

	public UUID getId() {
		return this.id;
	}

	public String getOwner() {
		return this.owner;
	}

	public String getText() {
		return this.text;
	}

	public OffsetDateTime getCreated() {
		return this.created;
	}

}
