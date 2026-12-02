/*
 * Copyright 2002-2013 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.springframework.oxm.jaxb;

import java.io.File;
import java.io.StringReader;

import javax.activation.DataHandler;
import javax.activation.FileDataSource;
import javax.xml.bind.JAXBElement;
import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlRootElement;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamReader;
import javax.xml.transform.Source;
import javax.xml.transform.sax.SAXSource;
import javax.xml.transform.stream.StreamSource;

import org.junit.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.oxm.AbstractUnmarshallerTests;
import org.springframework.oxm.Unmarshaller;
import org.springframework.oxm.XmlMappingException;
import org.springframework.oxm.jaxb.test.FlightType;
import org.springframework.oxm.jaxb.test.Flights;
import org.springframework.oxm.mime.MimeContainer;
import org.springframework.util.FileCopyUtils;
import org.springframework.util.xml.StaxUtils;
import org.xml.sax.InputSource;

import static org.junit.Assert.*;
import static org.mockito.BDDMockito.*;

public class Jaxb2UnmarshallerTests extends AbstractUnmarshallerTests {

	private static final String INPUT_STRING = "<tns:flights xmlns:tns=\"http://samples.springframework.org/flight\">" +
			"<tns:flight><tns:number>42</tns:number></tns:flight></tns:flights>";

	private Jaxb2Marshaller unmarshaller;

	@Override
	public Unmarshaller createUnmarshaller() throws Exception {
		unmarshaller = new Jaxb2Marshaller();
		unmarshaller.setContextPath("org.springframework.oxm.jaxb.test");
		unmarshaller.setSchema(new ClassPathResource("org/springframework/oxm/flight.xsd"));
		unmarshaller.afterPropertiesSet();
		return unmarshaller;
	}

	@Test
	public void marshalAttachments() throws Exception {
		unmarshaller = new Jaxb2Marshaller();
		unmarshaller.setClassesToBeBound(BinaryObject.class);
		unmarshaller.setMtomEnabled(true);
		unmarshaller.afterPropertiesSet();
		MimeContainer mimeContainer = mock(MimeContainer.class);

		Resource logo = new ClassPathResource("spring-ws.png", getClass());
		DataHandler dataHandler = new DataHandler(new FileDataSource(logo.getFile()));

		given(mimeContainer.isXopPackage()).willReturn(true);
		given(mimeContainer.getAttachment("<6b76528d-7a9c-4def-8e13-095ab89e9bb7@http://springframework.org/spring-ws>")).willReturn(dataHandler);
		given(mimeContainer.getAttachment("<99bd1592-0521-41a2-9688-a8bfb40192fb@http://springframework.org/spring-ws>")).willReturn(dataHandler);
		given(mimeContainer.getAttachment("696cfb9a-4d2d-402f-bb5c-59fa69e7f0b3@spring-ws.png")).willReturn(dataHandler);
		String content = "<binaryObject xmlns='http://springframework.org/spring-ws'>" + "<bytes>" +
				"<xop:Include href='cid:6b76528d-7a9c-4def-8e13-095ab89e9bb7@http://springframework.org/spring-ws' xmlns:xop='http://www.w3.org/2004/08/xop/include'/>" +
				"</bytes>" + "<dataHandler>" +
				"<xop:Include href='cid:99bd1592-0521-41a2-9688-a8bfb40192fb@http://springframework.org/spring-ws' xmlns:xop='http://www.w3.org/2004/08/xop/include'/>" +
				"</dataHandler>" +
				"<swaDataHandler>696cfb9a-4d2d-402f-bb5c-59fa69e7f0b3@spring-ws.png</swaDataHandler>" +
				"</binaryObject>";

		StringReader reader = new StringReader(content);
		Object result = unmarshaller.unmarshal(new StreamSource(reader), mimeContainer);
		assertTrue("Result is not a BinaryObject", result instanceof BinaryObject);
		BinaryObject object = (BinaryObject) result;
		assertNotNull("bytes property not set", object.getBytes());
		assertTrue("bytes property not set", object.getBytes().length > 0);
		assertNotNull("datahandler property not set", object.getSwaDataHandler());
	}

	@Override
	protected void testFlights(Object o) {
		Flights flights = (Flights) o;
		assertNotNull("Flights is null", flights);
		assertEquals("Invalid amount of flight elements", 1, flights.getFlight().size());
		testFlight(flights.getFlight().get(0));
	}

	@Override
	protected void testFlight(Object o) {
		FlightType flight = (FlightType) o;
		assertNotNull("Flight is null", flight);
		assertEquals("Number is invalid", 42L, flight.getNumber());
	}

	@Test
	@Override
	public void unmarshalPartialStaxSourceXmlStreamReader() throws Exception {
		XMLInputFactory inputFactory = XMLInputFactory.newInstance();
		XMLStreamReader streamReader = inputFactory.createXMLStreamReader(new StringReader(INPUT_STRING));
		streamReader.nextTag(); // skip to flights
		streamReader.nextTag(); // skip to flight
		Source source = StaxUtils.createStaxSource(streamReader);
		JAXBElement<FlightType> element = (JAXBElement<FlightType>) unmarshaller.unmarshal(source);
		FlightType flight = element.getValue();
		testFlight(flight);
	}

	@Test
	public void unmarshalExternalEntityNotResolved() throws Exception {
		File external = File.createTempFile("external", ".txt");
		external.deleteOnExit();
		FileCopyUtils.copy("Foo Bar".getBytes("UTF-8"), external);
		String content = "<!DOCTYPE root [" +
				"  <!ELEMENT external ANY >\n" +
				"  <!ENTITY ext SYSTEM \"" + external.toURI() + "\" >]>" +
				"  <externalEntityHolder><external>&ext;</external></externalEntityHolder>";

		Jaxb2Marshaller marshaller = new Jaxb2Marshaller();
		marshaller.setClassesToBeBound(ExternalEntityHolder.class);
		marshaller.setSupportDtd(true);
		marshaller.afterPropertiesSet();

		ExternalEntityHolder result = (ExternalEntityHolder) marshaller.unmarshal(
				new StreamSource(new StringReader(content)));
		assertFalse("External entity resolved from StreamSource",
				result.external != null && result.external.contains("Foo Bar"));

		result = (ExternalEntityHolder) marshaller.unmarshal(
				new SAXSource(new InputSource(new StringReader(content))));
		assertFalse("External entity resolved from SAXSource",
				result.external != null && result.external.contains("Foo Bar"));
	}

	@Test
	public void unmarshalExternalDtdAndParameterEntityNotResolved() throws Exception {
		// The referenced resource is not a valid DTD, so parsing fails if it is fetched
		File external = File.createTempFile("external", ".txt");
		external.deleteOnExit();
		FileCopyUtils.copy("Foo Bar".getBytes("UTF-8"), external);
		String externalDtd = "<!DOCTYPE externalEntityHolder SYSTEM \"" + external.toURI() + "\">" +
				"<externalEntityHolder><external>1</external></externalEntityHolder>";
		String externalParameterEntity = "<!DOCTYPE externalEntityHolder [" +
				"  <!ENTITY % pe SYSTEM \"" + external.toURI() + "\" >\n" +
				"  %pe; ]>" +
				"<externalEntityHolder><external>1</external></externalEntityHolder>";

		Jaxb2Marshaller marshaller = new Jaxb2Marshaller();
		marshaller.setClassesToBeBound(ExternalEntityHolder.class);
		marshaller.setSupportDtd(true);
		marshaller.afterPropertiesSet();

		for (String content : new String[] {externalDtd, externalParameterEntity}) {
			ExternalEntityHolder result = (ExternalEntityHolder) marshaller.unmarshal(
					new StreamSource(new StringReader(content)));
			assertEquals("1", result.external);

			result = (ExternalEntityHolder) marshaller.unmarshal(
					new SAXSource(new InputSource(new StringReader(content))));
			assertEquals("1", result.external);
		}
	}

	@Test
	public void unmarshalXmlBombDtdDisallowed() throws Exception {
		// https://en.wikipedia.org/wiki/Billion_laughs
		String content = "<?xml version=\"1.0\"?>\n" +
				"<!DOCTYPE lolz [\n" +
				" <!ENTITY lol \"lol\">\n" +
				" <!ELEMENT lolz (#PCDATA)>\n" +
				" <!ENTITY lol1 \"&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;\">\n" +
				" <!ENTITY lol2 \"&lol1;&lol1;&lol1;&lol1;&lol1;&lol1;&lol1;&lol1;&lol1;&lol1;\">\n" +
				" <!ENTITY lol3 \"&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;\">\n" +
				" <!ENTITY lol4 \"&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;\">\n" +
				" <!ENTITY lol5 \"&lol4;&lol4;&lol4;&lol4;&lol4;&lol4;&lol4;&lol4;&lol4;&lol4;\">\n" +
				" <!ENTITY lol6 \"&lol5;&lol5;&lol5;&lol5;&lol5;&lol5;&lol5;&lol5;&lol5;&lol5;\">\n" +
				" <!ENTITY lol7 \"&lol6;&lol6;&lol6;&lol6;&lol6;&lol6;&lol6;&lol6;&lol6;&lol6;\">\n" +
				" <!ENTITY lol8 \"&lol7;&lol7;&lol7;&lol7;&lol7;&lol7;&lol7;&lol7;&lol7;&lol7;\">\n" +
				" <!ENTITY lol9 \"&lol8;&lol8;&lol8;&lol8;&lol8;&lol8;&lol8;&lol8;&lol8;&lol8;\">\n" +
				"]>\n" +
				"<externalEntityHolder><external>&lol9;</external></externalEntityHolder>";

		Jaxb2Marshaller marshaller = new Jaxb2Marshaller();
		marshaller.setClassesToBeBound(ExternalEntityHolder.class);
		marshaller.afterPropertiesSet();

		try {
			marshaller.unmarshal(new StreamSource(new StringReader(content)));
			fail("DOCTYPE must be disallowed for StreamSource");
		}
		catch (XmlMappingException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("DOCTYPE"));
		}

		try {
			marshaller.unmarshal(new SAXSource(new InputSource(new StringReader(content))));
			fail("DOCTYPE must be disallowed for SAXSource");
		}
		catch (XmlMappingException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("DOCTYPE"));
		}
	}


	@XmlRootElement
	public static class ExternalEntityHolder {

		@XmlElement(required = false)
		public String external;

	}

}
