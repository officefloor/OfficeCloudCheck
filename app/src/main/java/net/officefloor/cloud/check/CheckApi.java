package net.officefloor.cloud.check;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import jakarta.persistence.EntityManager;
import net.officefloor.cloud.authentication.CognitoClaims;
import net.officefloor.cloud.email.Email;
import net.officefloor.cloud.email.EmailSender;
import net.officefloor.server.http.HttpException;
import net.officefloor.server.http.HttpStatus;
import net.officefloor.web.HttpObject;
import net.officefloor.web.ObjectResponse;
import net.officefloor.web.security.HttpAccess;

/**
 * API of the check application. Every call needs a signed in user.
 *
 * @author Daniel Sagenschneider
 */
public class CheckApi {

	/**
	 * Longest note kept.
	 */
	public static final int MAX_NOTE_LENGTH = 1000;

	/**
	 * Note to add.
	 */
	@HttpObject
	public static class NoteRequest {
		public String text;
	}

	/**
	 * Note as returned.
	 */
	public static class NoteView {
		public String id;
		public String text;
		public String created;

		public NoteView(Note note) {
			this.id = note.getId().toString();
			this.text = note.getText();
			this.created = note.getCreated().toString();
		}
	}

	/**
	 * Email to send.
	 */
	@HttpObject
	public static class EmailRequest {
		public String to;
	}

	/**
	 * Email sent.
	 */
	public static class EmailSent {
		public String messageId;

		public EmailSent(String messageId) {
			this.messageId = messageId;
		}
	}

	@HttpAccess
	public void listNotes(CognitoClaims user, EntityManager entityManager,
			ObjectResponse<List<NoteView>> response) {
		List<Note> notes = entityManager
				.createQuery("SELECT n FROM Note n WHERE n.owner = :owner ORDER BY n.created", Note.class)
				.setParameter("owner", user.getSubject()).getResultList();
		response.send(notes.stream().map(NoteView::new).toList());
	}

	@HttpAccess
	public void addNote(NoteRequest request, CognitoClaims user, EntityManager entityManager,
			ObjectResponse<NoteView> response) {
		String text = (request.text == null) ? "" : request.text.trim();
		if (text.isEmpty() || (text.length() > MAX_NOTE_LENGTH)) {
			throw new HttpException(HttpStatus.BAD_REQUEST);
		}
		Note note = new Note(user.getSubject(), text, OffsetDateTime.now(ZoneOffset.UTC));
		entityManager.persist(note); // OfficeFloor manages the transaction
		response.send(new NoteView(note));
	}

	@HttpAccess
	public void sendEmail(EmailRequest request, CognitoClaims user, EmailSender sender,
			ObjectResponse<EmailSent> response) throws Exception {
		String to = (request.to == null) ? "" : request.to.trim();
		if (!to.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
			throw new HttpException(HttpStatus.BAD_REQUEST);
		}
		String messageId = sender.send(Email.builder().to(to).subject("OfficeCloud check")
				.text("This email was sent by the OfficeCloud check application, for "
						+ user.getUsername() + ".")
				.build());
		response.send(new EmailSent(messageId));
	}

}
