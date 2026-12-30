package com.aleksandar_damnjanovic.fn_streamer;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class FnStreamerApplicationTests {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void contextLoads() {
	}

	@Test
	void streamNodeStatusAndOnceIngestLifecycle() throws Exception {
		String rawPass = "stream_secret_123";
		String passHash = HexFormat.of().formatHex(
				MessageDigest.getInstance("SHA-256").digest(rawPass.getBytes(StandardCharsets.UTF_8)));
		String delPass = "del_secret_123";
		String delHash = HexFormat.of().formatHex(
				MessageDigest.getInstance("SHA-256").digest(delPass.getBytes(StandardCharsets.UTF_8)));

		String attachPayload = """
				{
				  "streamNodes": [
				    {
				      "index": 43,
				      "name": "Camera Stream",
				      "topic": "cam_stream",
				      "user": "cam_user",
				      "password": "%s",
				      "controls": [
				        {"varName": "$snapOnce", "mode": "once", "extension": ".jpg"},
				        {"varName": "$liveFeed", "mode": "continuous", "extension": ".mp4"}
				      ]
				    }
				  ],
				  "delegates": [
				    {
				      "index": 10,
				      "username": "phone_user",
				      "password": "%s",
				      "allowedRefs": ["$43$snapOnce", "$43$liveFeed"]
				    }
				  ]
				}
				""".formatted(passHash, delHash);

		mockMvc.perform(post("/api/admin/attach")
						.header("X-Streamer-User", "streamer_admin")
						.header("X-Streamer-Pass", "streamer_pass")
						.contentType(MediaType.APPLICATION_JSON)
						.content(attachPayload))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok").value(true))
				.andExpect(jsonPath("$.attachedStreamCount").value(1));

		// Unauthenticated stream status check fails with 401
		mockMvc.perform(get("/stream/status/cam_stream"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.ok").value(false));

		// Authenticated stream status check initially reports both channels closed
		mockMvc.perform(get("/stream/status/cam_stream")
						.header("X-Stream-User", "cam_user")
						.header("X-Stream-Pass", rawPass))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok").value(true))
				.andExpect(jsonPath("$.topic").value("cam_stream"))
				.andExpect(jsonPath("$.channels", hasSize(2)))
				.andExpect(jsonPath("$.channels[0].varName").value("snapOnce"))
				.andExpect(jsonPath("$.channels[0].open").value(false))
				.andExpect(jsonPath("$.channels[0].mode").value("once"))
				.andExpect(jsonPath("$.channels[1].varName").value("liveFeed"))
				.andExpect(jsonPath("$.channels[1].open").value(false))
				.andExpect(jsonPath("$.channels[1].mode").value("continuous"));

		// Open once channel via admin API
		mockMvc.perform(post("/api/admin/channel/open")
						.header("X-Streamer-User", "streamer_admin")
						.header("X-Streamer-Pass", "streamer_pass")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"topic\":\"cam_stream\",\"varName\":\"$snapOnce\",\"mode\":\"once\",\"extension\":\".jpg\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.open").value(true));

		mockMvc.perform(get("/stream/status/cam_stream/snapOnce")
						.header("X-Stream-User", "cam_user")
						.header("X-Stream-Pass", rawPass))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.open").value(true))
				.andExpect(jsonPath("$.mode").value("once"))
				.andExpect(jsonPath("$.extension").value(".jpg"));

		// Stream node posts JPEG bytes once -> succeeds and auto-closes channel
		byte[] fakeJpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xD9};
		mockMvc.perform(post("/stream/cam_stream/snapOnce")
						.header("X-Stream-User", "cam_user")
						.header("X-Stream-Pass", rawPass)
						.content(fakeJpeg))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok").value(true))
				.andExpect(jsonPath("$.bytes").value(4))
				.andExpect(jsonPath("$.mode").value("once"));

		mockMvc.perform(get("/stream/status/cam_stream/snapOnce")
						.header("X-Stream-User", "cam_user")
						.header("X-Stream-Pass", rawPass))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.open").value(false))
				.andExpect(jsonPath("$.hasPayload").value(true));

		// Authorized delegate checks info and fetches uploaded JPEG (with since freshness check)
		mockMvc.perform(get("/stream/info/cam_stream/snapOnce")
						.header("X-Delegate-User", "phone_user")
						.header("X-Delegate-Pass", delPass))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok").value(true))
				.andExpect(jsonPath("$.hasPayload").value(true))
				.andExpect(jsonPath("$.mode").value("once"))
				.andExpect(jsonPath("$.extension").value(".jpg"));

		mockMvc.perform(get("/stream/cam_stream/snapOnce?since=9999999999999")
						.header("X-Delegate-User", "phone_user")
						.header("X-Delegate-Pass", delPass))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.pending").value(true));

		mockMvc.perform(get("/stream/cam_stream/snapOnce")
						.header("X-Delegate-User", "phone_user")
						.header("X-Delegate-Pass", delPass))
				.andExpect(status().isOk())
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().exists("ETag"))
				.andExpect(content().contentType(MediaType.IMAGE_JPEG))
				.andExpect(content().bytes(fakeJpeg));

		var snapRes = mockMvc.perform(get("/stream/cam_stream/snapOnce")
						.header("X-Delegate-User", "phone_user")
						.header("X-Delegate-Pass", delPass))
				.andExpect(status().isOk())
				.andReturn();
		String snapEtag = snapRes.getResponse().getHeader("ETag");
		mockMvc.perform(get("/stream/cam_stream/snapOnce")
						.header("X-Delegate-User", "phone_user")
						.header("X-Delegate-Pass", delPass)
						.header("If-None-Match", snapEtag))
				.andExpect(status().isNotModified());

		// Continuous channel open/close reflects in status endpoint
		mockMvc.perform(post("/api/admin/channel/open")
						.header("X-Streamer-User", "streamer_admin")
						.header("X-Streamer-Pass", "streamer_pass")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"topic\":\"cam_stream\",\"varName\":\"$liveFeed\",\"mode\":\"continuous\",\"extension\":\".mp4\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.open").value(true));

		mockMvc.perform(get("/stream/status/cam_stream/liveFeed")
						.header("X-Stream-User", "cam_user")
						.header("X-Stream-Pass", rawPass))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.open").value(true))
				.andExpect(jsonPath("$.mode").value("continuous"));

		mockMvc.perform(post("/api/admin/channel/close")
						.header("X-Streamer-User", "streamer_admin")
						.header("X-Streamer-Pass", "streamer_pass")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"topic\":\"cam_stream\",\"varName\":\"$liveFeed\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.open").value(false));

		// Empty attach detaches all stream nodes and closes channel state
		mockMvc.perform(post("/api/admin/attach")
						.header("X-Streamer-User", "streamer_admin")
						.header("X-Streamer-Pass", "streamer_pass")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"streamNodes\":[],\"delegates\":[]}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.attachedStreamCount").value(0))
				.andExpect(jsonPath("$.authorizedDelegateCount").value(0));

		mockMvc.perform(get("/stream/status/cam_stream")
						.header("X-Stream-User", "cam_user")
						.header("X-Stream-Pass", rawPass))
				.andExpect(status().isUnauthorized());
	}
}
