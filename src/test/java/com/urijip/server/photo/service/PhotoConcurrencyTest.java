package com.urijip.server.photo.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import com.urijip.server.LocalStackTestConfiguration;
import com.urijip.server.TestcontainersConfiguration;
import com.urijip.server.family.dto.request.FamilyCreateRequest;
import com.urijip.server.family.service.FamilyService;
import com.urijip.server.global.exception.BusinessException;
import com.urijip.server.global.exception.ErrorCode;
import com.urijip.server.member.entity.User;
import com.urijip.server.member.repository.UserRepository;
import com.urijip.server.photo.dto.request.AlbumCreateRequest;
import com.urijip.server.photo.dto.request.PhotoCommentCreateRequest;
import com.urijip.server.photo.dto.response.PhotoCommentResponse;
import com.urijip.server.photo.entity.Album;
import com.urijip.server.photo.entity.Photo;
import com.urijip.server.photo.repository.AlbumRepository;
import com.urijip.server.photo.repository.PhotoRepository;
import com.urijip.server.support.Concurrently;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

// 사진·댓글을 지우는 요청이 겹치는 경우(버튼 두 번, 같은 앨범의 사진을 동시에 지움, 지우는 사진에 댓글을 담).
// 어느 쪽이 먼저든 500 없이 처리되고, 앨범의 대표 사진은 남은 사진을 가리켜야 한다.
// 각 요청이 트랜잭션을 커밋해야 하므로 테스트에 트랜잭션을 걸지 않고, 만든 행은 직접 지운다.
@SpringBootTest
@Import({TestcontainersConfiguration.class, LocalStackTestConfiguration.class})
class PhotoConcurrencyTest {

	@Autowired
	private PhotoService photoService;

	@Autowired
	private PhotoCommentService photoCommentService;

	@Autowired
	private AlbumService albumService;

	@Autowired
	private FamilyService familyService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private AlbumRepository albumRepository;

	@Autowired
	private PhotoRepository photoRepository;

	@Autowired
	private TransactionTemplate transactionTemplate;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private User mom;

	private Long familyId;

	private Long albumId;

	@BeforeEach
	void setUp() {
		mom = userRepository.save(User.builder().email("photo-mom@example.com").password("encoded-password")
				.name("김엄마").build());
		familyId = familyService.create(mom.getId(), new FamilyCreateRequest("우리집")).id();
		albumId = albumService.create(familyId, mom.getId(), new AlbumCreateRequest("여행")).id();
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.update("UPDATE albums SET cover_photo_id = NULL WHERE id = ?", albumId);
		jdbcTemplate.update(
				"DELETE FROM photo_comments WHERE photo_id IN (SELECT id FROM photos WHERE album_id = ?)", albumId);
		jdbcTemplate.update("DELETE FROM photos WHERE album_id = ?", albumId);
		jdbcTemplate.update("DELETE FROM albums WHERE id = ?", albumId);
		jdbcTemplate.update("DELETE FROM family_members WHERE family_id = ?", familyId);
		jdbcTemplate.update("DELETE FROM families WHERE id = ?", familyId);
		jdbcTemplate.update("DELETE FROM users WHERE id = ?", mom.getId());
	}

	@RepeatedTest(3)
	void deletingPhotoTwiceAtOnceDeletesOnceAndRejectsTheOther() throws Exception {
		Long photoId = savePhotos(1).getFirst();

		List<Object> results = Concurrently.run(() -> deletePhoto(photoId), () -> deletePhoto(photoId));

		assertThat(results).filteredOn("deleted"::equals).hasSize(1);
		assertThat(results).filteredOn(result -> !"deleted".equals(result)).singleElement()
				.satisfies(result -> assertError(result, ErrorCode.PHOTO_NOT_FOUND));
		assertThat(coverPhotoId()).isNull();
	}

	@RepeatedTest(3)
	void deletingCoverAndNextPhotoAtOnceLeavesRemainingPhotoAsCover() throws Exception {
		// 대표 사진(가장 최근)을 지우면 그다음 사진이 대표가 되는데, 그 사진도 동시에 지워지는 경우.
		List<Long> photoIds = savePhotos(3);
		Long remaining = photoIds.get(0);

		List<Object> results = Concurrently.run(() -> deletePhoto(photoIds.get(2)),
				() -> deletePhoto(photoIds.get(1)));

		assertThat(results).containsOnly("deleted");
		assertThat(coverPhotoId()).isEqualTo(remaining);
	}

	@RepeatedTest(3)
	void commentingOnPhotoBeingDeletedDoesNotFail() throws Exception {
		Long photoId = savePhotos(1).getFirst();

		List<Object> results = Concurrently.run(() -> deletePhoto(photoId),
				() -> photoCommentService.create(photoId, mom.getId(), new PhotoCommentCreateRequest("예쁘다")));

		assertThat(results.get(0)).isEqualTo("deleted");
		if (!(results.get(1) instanceof PhotoCommentResponse)) {
			assertError(results.get(1), ErrorCode.PHOTO_NOT_FOUND);
		}
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM photo_comments WHERE photo_id = ?",
				Integer.class, photoId)).isZero();
	}

	@RepeatedTest(3)
	void deletingCommentTwiceAtOnceDeletesOnceAndRejectsTheOther() throws Exception {
		Long photoId = savePhotos(1).getFirst();
		Long commentId = photoCommentService.create(photoId, mom.getId(), new PhotoCommentCreateRequest("예쁘다"))
				.id();

		List<Object> results = Concurrently.run(() -> deleteComment(commentId), () -> deleteComment(commentId));

		assertThat(results).filteredOn("deleted"::equals).hasSize(1);
		assertThat(results).filteredOn(result -> !"deleted".equals(result)).singleElement()
				.satisfies(result -> assertError(result, ErrorCode.COMMENT_NOT_FOUND));
	}

	private Object deletePhoto(Long photoId) {
		photoService.delete(photoId, mom.getId());
		return "deleted";
	}

	private Object deleteComment(Long commentId) {
		photoCommentService.delete(commentId, mom.getId());
		return "deleted";
	}

	// S3 없이 행만 만든다. 가장 최근 사진이 대표 사진이다.
	private List<Long> savePhotos(int count) {
		return transactionTemplate.execute(status -> {
			Album album = albumRepository.findById(albumId).orElseThrow();
			List<Photo> photos = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				photos.add(photoRepository.save(Photo.builder().album(album).uploader(mom)
						.imageKey("families/" + familyId + "/photo-" + i + ".jpg")
						.thumbnailKey("families/" + familyId + "/photo-" + i + "-thumb.jpg").build()));
			}
			album.changeCoverPhoto(photos.getLast());
			return photos.stream().map(Photo::getId).toList();
		});
	}

	private Long coverPhotoId() {
		return jdbcTemplate.queryForObject("SELECT cover_photo_id FROM albums WHERE id = ?", Long.class, albumId);
	}

	private void assertError(Object result, ErrorCode errorCode) {
		assertThat(result).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(errorCode));
	}

}
