package net.officefloor.cloud.check;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import net.officefloor.cloud.authentication.CognitoClaims;
import net.officefloor.cloud.email.Email;
import net.officefloor.cloud.email.EmailSender;
import net.officefloor.cloud.storage.FileStore;
import net.officefloor.server.http.HttpException;
import net.officefloor.server.http.HttpStatus;
import net.officefloor.web.HttpObject;
import net.officefloor.web.ObjectResponse;
import net.officefloor.web.security.HttpAccess;

/**
 * API of the check application. Every call needs a signed in user, except
 * listing the providers to sign in with.
 *
 * @author Daniel Sagenschneider
 */
public class CheckApi {

	/**
	 * Longest note kept.
	 */
	public static final int MAX_NOTE_LENGTH = 1000;

	/**
	 * Largest image uploaded.
	 */
	public static final long MAX_IMAGE_BYTES = 5 * 1024 * 1024;

	/**
	 * Kinds of image accepted.
	 */
	public static final Set<String> IMAGE_TYPES = Set.of("image/png", "image/jpeg", "image/gif", "image/webp");

	/**
	 * How long an address to upload or show an image works.
	 */
	private static final Duration IMAGE_URL_DURATION = Duration.ofMinutes(10);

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

	/**
	 * Image to upload.
	 */
	@HttpObject
	public static class ImageRequest {
		public String contentType;
		public long size;
	}

	/**
	 * Where the browser uploads the image to.
	 */
	public static class ImageUpload {
		public String uploadUrl;

		public ImageUpload(String uploadUrl) {
			this.uploadUrl = uploadUrl;
		}
	}

	/**
	 * Image as returned.
	 */
	public static class ImageView {
		public String url;

		public ImageView(String url) {
			this.url = url;
		}
	}

	public void listProviders(ObjectResponse<List<String>> response) {
		String providers = CheckApplication.setting(CheckApplication.PROVIDERS, "");
		response.send(Arrays.stream(providers.split(",")).map(String::trim).filter((id) -> !id.isEmpty()).toList());
	}

	@HttpAccess
	public void addImage(ImageRequest request, CognitoClaims user, FileStore files,
			ObjectResponse<ImageUpload> response) {
		if ((request.contentType == null) || !IMAGE_TYPES.contains(request.contentType) || (request.size <= 0)
				|| (request.size > MAX_IMAGE_BYTES)) {
			throw new HttpException(HttpStatus.BAD_REQUEST);
		}
		// Ordered by when uploaded
		String key = imagePrefix(user) + String.format("%013d", Instant.now().toEpochMilli()) + "-" + UUID.randomUUID();
		response.send(new ImageUpload(
				files.uploadUrl(key, request.contentType, request.size, IMAGE_URL_DURATION).toString()));
	}

	@HttpAccess
	public void listImages(CognitoClaims user, FileStore files, ObjectResponse<List<ImageView>> response) {
		response.send(files.list(imagePrefix(user)).stream().sorted()
				.map((key) -> new ImageView(files.downloadUrl(key, IMAGE_URL_DURATION, null).toString())).toList());
	}

	private static String imagePrefix(CognitoClaims user) {
		return "images/" + user.getSubject() + "/";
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
