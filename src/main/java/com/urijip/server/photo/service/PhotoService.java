package com.urijip.server.photo.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import com.urijip.server.family.service.FamilyDeletedEvent;
import com.urijip.server.global.exception.BusinessException;
import com.urijip.server.global.exception.ErrorCode;
import com.urijip.server.global.response.PageResponse;
import com.urijip.server.global.storage.FileStorage;
import com.urijip.server.member.entity.User;
import com.urijip.server.member.service.UserService;
import com.urijip.server.photo.dto.request.PhotoPageRequest;
import com.urijip.server.photo.dto.response.PhotoResponse;
import com.urijip.server.photo.entity.Album;
import com.urijip.server.photo.entity.Photo;
import com.urijip.server.photo.repository.AlbumRepository;
import com.urijip.server.photo.repository.PhotoCommentRepository;
import com.urijip.server.photo.repository.PhotoRepository;
import com.urijip.server.photo.service.ImageProcessor.ProcessedImage;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
public class PhotoService {

	static final int MAX_UPLOAD_COUNT = 10;

	private final PhotoRepository photoRepository;
	private final AlbumRepository albumRepository;
	private final PhotoCommentRepository photoCommentRepository;
	private final AlbumService albumService;
	private final UserService userService;
	private final ImageProcessor imageProcessor;
	private final FileStorage fileStorage;
	private final PhotoFileCleaner photoFileCleaner;
	private final ApplicationEventPublisher eventPublisher;
	private final TransactionTemplate transactionTemplate;

	@Transactional(readOnly = true)
	public PageResponse<PhotoResponse> getPhotos(Long albumId, Long userId, PhotoPageRequest request) {
		albumService.getAccessibleAlbum(albumId, userId);

		PageRequest pageable = PageRequest.of(request.pageOrDefault(), request.sizeOrDefault(),
				Sort.by(Sort.Direction.DESC, "id"));
		return PageResponse.from(photoRepository.findByAlbumId(albumId, pageable).map(this::toResponse));
	}

	// S3 업로드는 오래 걸릴 수 있어 트랜잭션 밖에서 한다. 파일을 모두 올린 뒤 짧은 트랜잭션으로 행을 저장하고,
	// 중간에 실패하면 이미 올린 파일을 지운다.
	public List<PhotoResponse> upload(Long albumId, Long userId, List<MultipartFile> files) {
		if (files == null || files.isEmpty()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		if (files.size() > MAX_UPLOAD_COUNT) {
			throw new BusinessException(ErrorCode.TOO_MANY_PHOTOS);
		}
		Long familyId = albumService.getAccessibleAlbum(albumId, userId).getFamily().getId();

		List<String> uploadedKeys = new ArrayList<>();
		try {
			List<UploadedPhoto> uploaded = new ArrayList<>();
			for (MultipartFile file : files) {
				uploaded.add(uploadFile(familyId, albumId, imageProcessor.process(file), uploadedKeys));
			}
			return transactionTemplate.execute(status -> savePhotos(albumId, userId, uploaded));
		} catch (RuntimeException e) {
			photoFileCleaner.deleteQuietly(uploadedKeys);
			throw e;
		}
	}

	// 올린 사람만 지울 수 있다.
	@Transactional
	public void delete(Long photoId, Long userId) {
		Photo photo = lockPhoto(photoId).orElseThrow(() -> new BusinessException(ErrorCode.PHOTO_NOT_FOUND));
		albumService.getAccessibleAlbum(photo.getAlbum().getId(), userId);
		if (!photo.getUploader().getId().equals(userId)) {
			throw new BusinessException(ErrorCode.NOT_PHOTO_UPLOADER);
		}

		remove(photo);
	}

	// 관리자가 신고된 사진을 지울 때 쓴다. 올린 사람인지 보지 않으며, 이미 없는 사진이면 아무것도 하지 않는다.
	@Transactional
	public void deleteByAdmin(Long photoId) {
		lockPhoto(photoId).ifPresent(this::remove);
	}

	// 관리자가 신고된 사진을 볼 때 쓴다. 가족 멤버인지 보지 않으며, 없는 id는 건너뛴다.
	@Transactional(readOnly = true)
	public List<PhotoResponse> getPhotos(Collection<Long> photoIds) {
		return photoRepository.findByIdIn(photoIds).stream().map(this::toResponse).toList();
	}

	// 관리자가 회원의 신고 이력을 볼 때 쓴다. 지운 사진은 없다.
	@Transactional(readOnly = true)
	public List<Long> getPhotoIdsUploadedBy(Long userId) {
		return photoRepository.findIdsByUploaderId(userId);
	}

	// 사진이 없으면 404, 요청자가 사진이 있는 가족의 멤버가 아니면 403.
	@Transactional(readOnly = true)
	public Photo getAccessiblePhoto(Long photoId, Long userId) {
		Photo photo = photoRepository.findWithAlbumById(photoId)
				.orElseThrow(() -> new BusinessException(ErrorCode.PHOTO_NOT_FOUND));
		albumService.getAccessibleAlbum(photo.getAlbum().getId(), userId);
		return photo;
	}

	// 댓글을 다는 동안 사진이 지워지지 않게 사진 행을 잠가(FOR SHARE) 읽는다. 지우는 중이면 끝날 때까지 기다리고,
	// 그새 지워졌으면 404. 요청자가 사진이 있는 가족의 멤버가 아니면 403.
	@Transactional
	public Photo lockAccessiblePhoto(Long photoId, Long userId) {
		Photo photo = photoRepository.findForShareById(photoId)
				.orElseThrow(() -> new BusinessException(ErrorCode.PHOTO_NOT_FOUND));
		albumService.getAccessibleAlbum(photo.getAlbum().getId(), userId);
		return photo;
	}

	// 사진이 많을 수 있어 행마다 지우지 않고 쿼리 몇 번으로 지운다. 댓글은 사진을 참조하므로 먼저 지우고,
	// albums와 photos가 서로를 참조하므로 대표 사진을 비운 뒤 사진, 앨범 순으로 지운다. S3 파일은 커밋 뒤에 지운다.
	@EventListener
	public void onFamilyDeleted(FamilyDeletedEvent event) {
		Long familyId = event.familyId();
		List<String> keys = photoRepository.findFileKeysByFamilyId(familyId).stream()
				.flatMap(photo -> Stream.of(photo.getImageKey(), photo.getThumbnailKey()))
				.toList();

		photoCommentRepository.deleteByFamilyId(familyId);
		albumRepository.clearCoverPhotoByFamilyId(familyId);
		photoRepository.deleteByFamilyId(familyId);
		albumRepository.deleteByFamilyId(familyId);

		if (!keys.isEmpty()) {
			eventPublisher.publishEvent(new PhotoFilesDeletedEvent(keys));
		}
	}

	// 지울 사진의 앨범을 먼저 잠가 같은 앨범의 사진 지우기·올리기를 한 번에 하나씩 처리하고, 사진은 그 뒤 잠가 읽는다.
	// 잠그는 순서는 늘 앨범 → 사진이다. 사진 엔티티를 먼저 읽으면 앨범을 잠가 읽어도 옛 대표 사진이 남으므로 앨범 id만 읽는다.
	private Optional<Photo> lockPhoto(Long photoId) {
		return photoRepository.findAlbumIdById(photoId)
				.flatMap(albumId -> {
					albumRepository.findForUpdateById(albumId);
					return photoRepository.findForUpdateById(photoId);
				});
	}

	// 대표 사진이면 남은 사진 중 가장 최근 것이 대표가 된다. 댓글도 함께 지우고, S3 파일은 커밋 뒤에 지운다.
	private void remove(Photo photo) {
		Album album = photo.getAlbum();
		if (album.getCoverPhoto() != null && album.getCoverPhoto().getId().equals(photo.getId())) {
			album.changeCoverPhoto(photoRepository.findFirstByAlbumIdAndIdNotOrderByIdDesc(album.getId(),
					photo.getId()).orElse(null));
		}
		photoCommentRepository.deleteByPhotoId(photo.getId());
		photoRepository.delete(photo);

		eventPublisher.publishEvent(new PhotoFilesDeletedEvent(List.of(photo.getImageKey(), photo.getThumbnailKey())));
	}

	private UploadedPhoto uploadFile(Long familyId, Long albumId, ProcessedImage image, List<String> uploadedKeys) {
		String baseKey = "families/%d/albums/%d/%s".formatted(familyId, albumId, UUID.randomUUID());
		String extension = image.format().extension();
		String imageKey = baseKey + "." + extension;
		String thumbnailKey = baseKey + "_thumb." + extension;

		fileStorage.upload(imageKey, image.original(), image.format().contentType());
		uploadedKeys.add(imageKey);
		fileStorage.upload(thumbnailKey, image.thumbnail(), image.format().contentType());
		uploadedKeys.add(thumbnailKey);

		return new UploadedPhoto(imageKey, thumbnailKey);
	}

	// 앨범을 잠가, 동시에 대표 사진이 지워져도 대표 사진이 비었는지 최신 값으로 본다.
	private List<PhotoResponse> savePhotos(Long albumId, Long userId, List<UploadedPhoto> uploaded) {
		albumRepository.findForUpdateById(albumId);
		Album album = albumService.getAccessibleAlbum(albumId, userId);
		User uploader = userService.getUser(userId);

		List<Photo> photos = photoRepository.saveAll(uploaded.stream()
				.map(file -> Photo.builder()
						.album(album)
						.uploader(uploader)
						.imageKey(file.imageKey())
						.thumbnailKey(file.thumbnailKey())
						.build())
				.toList());
		if (album.getCoverPhoto() == null) {
			album.changeCoverPhoto(photos.getFirst());
		}

		return photos.stream().map(this::toResponse).toList();
	}

	private PhotoResponse toResponse(Photo photo) {
		return PhotoResponse.of(photo, fileStorage.createUrl(photo.getThumbnailKey()),
				fileStorage.createUrl(photo.getImageKey()));
	}

	private record UploadedPhoto(String imageKey, String thumbnailKey) {
	}

}
