package com.urijip.server.photo.repository;

// 사진 한 장의 S3 key 두 개(원본, 썸네일). 엔티티를 읽지 않고 key만 가져올 때 쓴다.
public interface PhotoFileKeys {

	String getImageKey();

	String getThumbnailKey();

}
