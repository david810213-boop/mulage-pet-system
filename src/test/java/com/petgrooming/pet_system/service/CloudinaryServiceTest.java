package com.petgrooming.pet_system.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import com.petgrooming.pet_system.exception.MediaException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

/** 圖床設定錯誤時，上傳要回覆看得懂的錯誤訊息，不能變成 500。 */
class CloudinaryServiceTest {

    @Test
    void wrongAccountSettingsBecomeAFriendlyError() throws Exception {
        Cloudinary cloudinary = mock(Cloudinary.class);
        Uploader uploader = mock(Uploader.class);
        when(cloudinary.uploader()).thenReturn(uploader);
        when(uploader.upload(any(), anyMap())).thenThrow(new RuntimeException("Invalid cloud_name demo"));
        CloudinaryService service = new CloudinaryService(cloudinary);
        MockMultipartFile file = new MockMultipartFile("file", "logo.png", "image/png", new byte[] {1, 2, 3});

        assertThatThrownBy(() -> service.upload(file, "store"))
                .isInstanceOf(MediaException.class)
                .hasMessage("圖片上傳失敗，請稍後再試；一直失敗請聯絡店家");
    }
}
